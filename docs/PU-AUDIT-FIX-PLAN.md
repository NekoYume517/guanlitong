# 管院通 PU 活动功能审计与修复计划

审计日期：2026-12-01
审计范围：`app/src/main/java/com/sdmu/guanlitong/{data,ui}/pu/`
对照基准：PU 口袋校园 7.1.99 逆向结论（接口表、`QrCode` 实体、`QRCodeScanActivity` 结构、实测响应）

---

## 零、先说结论

当前实现把**学生侧**做对了（个人码、报名、活动列表），但**签到员侧**是断的：

- 详情页「签到」按钮实际调的是 **GPS 签到**，不是扫码签到
- 扫码页能认出个人码，但**没有动作入口**，拿到 uid 也无法提交
- 签到前置校验用的是**当前登录人**的报名状态，签到员会被判「未报名」

所以「让别人扫你的码」这条链在客户端只完成了一半。

---

## 一、离线核对：个人码实现是正确的

用独立实现生成的参考向量核对，结果逐字节吻合：

```
密文 Base64: JryPA/r/6rLP/1Y6yOm4ObwkUp1RawNtdWniX0ENldcvXmWw7Q0Ch4gaRA3PUZTvQ6yjvlD2ubI=
算法:        DES/ECB/PKCS5Padding, key = "TG123!@#"（只取前 8 字节）
明文:        xyhui://user/315859600000000/1795414044/253051600000
```

> 以上 uid / 账号 / 时间戳均为虚构样例，向量由 OpenSSL 3 legacy provider 生成并经 Python pycryptodome 交叉校验，不是真实账号。

对照 `PuPersonalCode.kt`：密钥、模式、前缀、字段顺序**全部正确**。`personalCode()` 取 `infocurr.id` 作 uid、取服务器秒作 ts，也正确。

**这部分不要动。**

---

## 二、问题清单

### P0 — 直接导致签到失败

#### P0-1 「签到」按钮走错接口

**位置**：`PuActions.signIn()`

```kotlin
val result = api.api("POST", "/apis/activity/signInGps", body)   // ← 错
```

**证据**：官方接口表里 `signIn`（扫码，参数 `activityId` + `mid`）与 `signInGps`（定位，参数 `activityId` + `signInAddress` + `signInRemark`）是两条独立路径。实测 `signInGps` 对扫码类活动返回：

```
code=9405  "活动未开放定位签到"
```

**影响**：详情页点签到，只要活动是 `signType=1`（扫码），必然失败。

**修复**：按 `baseInfo.signType` 分流

| signType | 接口 | 必需参数 |
|---|---|---|
| 1 / 2（扫码） | `POST /apis/activity/signIn` | `activityId`, `mid` |
| 3（外勤） | `POST /apis/activity/signInGps` | `activityId`, `signInAddress`, `signInRemark` |
| 4（活动码） | `GET /apis/activity/signIn/activity/code` | `activityId`, `timestamp`, `signInAddress`, 经纬度 |

---

#### P0-2 签到门槛用错了人的状态

**位置**：`whySignIn(base, status)`，被 `signIn` / `scanSignIn` / `codeSignIn` 三处调用

```kotlin
if (status.optIntLoose("hasJoin") != 1) return "未报名"
if (status.optIntLoose("hasSignIn") == 1) return "已签到，请勿重复"
```

这里的 `status` 是 `activityDetail().userStatus`，即**当前登录人**的状态。

**证据**：官方签到模型是「签到员扫学生」。签到员本人通常没有报名（`hasJoin=0`），但依然要能给别人签。服务端校验的是**操作人是否签到员**，不是操作人是否参与。

**影响**：签到员一进页面就被判「未报名」，根本发不出请求。

**修复**：
- 学生侧（自己签自己）：保留 `hasJoin` / `hasSignIn` 校验
- 签到员侧（扫别人）：**跳过** `hasJoin` / `hasSignIn`，只校验活动状态与签到窗口
- 拆成两个函数：`whySelfSignIn()` 与 `whyScanSignIn()`

---

#### P0-3 扫码页认出个人码，但没有动作入口

**位置**：`PuScanScreen.kt` → `UserResultCard(result)`

```kotlin
is PuScanResult.User -> UserResultCard(r)   // 只展示 uid / 明文，没有任何按钮
```

而 `ActivityResultCard` 有 `onSignIn`。

**证据**：官方 `QRCodeScanActivity` 的字段是 `eventId / eventName / lastCheckUserId / isNeedSignOut / mType`，方法链是 `Scan → parseData → getTimestamp → checkEvent → verifyTime → signIn`。说明签到员的流程是：

1. 先进入某个活动上下文（`getCanSignEventLists` 拉可签到活动，弹 `chooseEventDialog` 选）
2. 扫码拿到 `uid`
3. `signIn(activityId, uid)`

个人码只带 uid，**activityId 必须来自签到员所选的上下文**。

**修复**：新增「代签到」页面

```
选活动（canSignList 或手动填 ID）→ 扫码 → 解出 uid → 预览「给 {uid} 签到到 {活动}」→ 提交
```

`scanSignIn(activityId, raw)` 已经能接 uid，缺的是 UI 与活动上下文。

---

### P1 — 数据正确性

#### P1-1 活动码的 `code` 被当成 `mid`

**位置**：`PuActions.parseMid()`、`PuScan.parseJsonActivity()`

```kotlin
val mid = j.optString("code", j.optString("mid", "")).trim()   // code 是时间戳！
```

**证据**：`QrCode` 实体字段是 `code / id / title / type`，其中 `code` 是**时间戳**，`id` 才是 activityId。`type=1` = `EVENTCHECKIN`。

**影响**：扫活动码会拿时间戳当用户 uid 提交，服务端回「你不是活动成员」。

**修复**：
- 活动码 → 走 `codeSignIn(activityId, code)`（`/apis/activity/signIn/activity/code`）
- 个人码 → 走 `scanSignIn(activityId, uid)`（`/apis/activity/signIn`）
- `PuScanResult` 增加明确的 `kind` 枚举，不要让一处 `code` 两种语义

---

#### P1-2 活动码时间戳单位可疑（秒 vs 毫秒）

**位置**：`PuActions.signCode()`

```kotlin
var mid = sysTimeMs(api)      // 毫秒，13 位
```

**证据**：参考向量里的时间戳是**秒**（`1795414044`，10 位）。`/apis/system/time` 返回 `{"timestamp": 1796086405}` 也是秒。

**影响**：若活动码同样按秒校验，13 位毫秒会被判「过期」或「时间不合法」。

**修复**：`signCode` 改用 `serverSeconds(api)`，与 `personalCode()` 保持一致。

---

#### P1-3 缺扫码签退

**位置**：`PuActions.signOut()` 只调 `signOutGps`

**证据**：官方同时有 `signOut`（扫码）与 `signOutGps`（定位）。

**修复**：按 `signType` 分流，规则同 P0-1。

---

### P2 — 规则与边界

| 编号 | 位置 | 问题 | 建议 |
|---|---|---|---|
| P2-1 | `signWindow()` | 把 `endTime` 当签到截止，未用 `signStartTime + canSignInTime` | 用 `signStartTime` 起算，`canSignInTime` 决定开放时长；`endTime` 只作兜底 |
| P2-2 | `fitSignPayload()` | 120 字节上限 + full→cut→slim→raw 降级阶梯**无官方依据** | 二维码 Version 40-L 可容 ~2953 字节，无需降级。建议移除，或仅在实测超限时才截断 title |
| P2-3 | `PuSignCodeScreen` | 用 `canSignList()` 选活动，非签到员返回空列表 | 实测返回 `{"list": []}`，页面会无活动可选。需允许手填 activityId，或从「我的活动」取 |
| P2-4 | `PuApi.api()` | 额外发送 `school-id` 头，官方只有 `Authorization` | 低危，可保留；若要严格对齐可移除 |
| P2-5 | `signCode()` | 变量名 `mid` 实际存的是时间戳 | 改名 `ts`，避免后续误用（与 P1-1 同源） |

---

### 三、必须知道的前提

**普通学生账号无法自行签到，这不是客户端 bug。**

实测服务端对 `POST /apis/activity/signIn` 的判定顺序：

```
1. mid 是活动成员        ← 传自己的 uid 可通过
2. 操作人是签到员        ← 学生账号恒定失败 "不是签到员"
```

换任何人的 uid 都返回「不是签到员」；GPS 与活动码路径对扫码类活动直接「未开放」。所以 P0~P2 修完后：

- **有签到员账号** → 可以正常代签
- **只有学生账号** → 依然签不上，协议层没有自助入口

修复的价值在于：把客户端做到「有权限就能用」，而不是让它在这条链上自己断掉。

---

## 四、修复顺序

| 阶段 | 内容 | 验收 |
|---|---|---|
| 1 | P1-2 时间戳改秒；P2-5 变量改名 | 单测断言 `signCode.code` 长度 = 10 |
| 2 | P0-1 / P1-3 按 signType 分流签到签退 | 扫码类活动走 `signIn`；GPS 类走 `signInGps`；各自断言 URL 与 body |
| 3 | P0-2 拆分 `whySelfSignIn` / `whyScanSignIn` | 签到员（hasJoin=0）不再被判「未报名」 |
| 4 | P0-3 新增「代签到」页：选活动 → 扫码 → 提交 | 扫码解出 uid 后能发起 `signIn(activityId, uid)` |
| 5 | P1-1 扫描结果带 kind，活动码走 `codeSignIn` | 扫活动码不再把时间戳当 uid |
| 6 | P2-1 窗口判定；P2-2 移除降级；P2-3 活动来源 | 单元测试覆盖窗口边界 |

## 五、回归测试建议

`app/src/test/java/.../pu/` 补以下用例（纯 JVM，不打网络）：

1. `PuPersonalCodec` 用独立实现生成的参考向量断言解出 `xyhui://user/315859600000000/1795414044/253051600000`
2. `PuScan.classify` 对个人码 / 活动码 / 纯数字 / 乱串分别返回正确 kind
3. `signCode` 的 `code` 为 10 位秒级
4. `whyScanSignIn` 在 `hasJoin=0` 时返回空串（不阻断）
5. `pickSignEndpoint(signType)` 映射表全量覆盖 1/2/3/4

---

## 六、本次未改动

审计过程未修改任何源码，未向 PU 发送写请求。个人码参考向量由独立实现离线生成并校验。

---

## 九、修复落地记录（2026-12-01）

### 入口收敛

第二课堂服务的入口从 7 个收敛为 **2 个**：

| 入口 | id | 作用 |
|---|---|---|
| 我的签到码 | `pu.personalcode` | 出示个人二维码，每 30 秒自动换码 |
| 签到员扫码 | `pu.scan` | 扫学生个人码，代签到到指定活动 |

已移除：`pu.activities`、`pu.mine`、`pu.credit`、`pu.friends`、`pu.signcode`
（活动列表 / 我的活动 / 学时统计 / 好友 / 主办方签到码）。

连带调整：
- 桌面快捷入口改指 `pu.personalcode` 与 `pu.scan`；
- 桌面 PU 小组件点击改指 `pu.personalcode`；
- 活动详情页移除「主办方签到码」卡片；
- 移除已无归属的 `RecentCompletionSummary.PU_JOINED`。

### 我的签到码：本地换码

- 首次（及每 300 秒、手动刷新）向服务端取一次 uid / username / 服务端秒 / 刷新间隔；
- 其余时间**每秒本地推进时间戳并重新 DES 加密**，不再发请求；
- 时间戳以服务端时间锚定，避免签到员端时间校验失败；
- 每 30 秒触发一次换码，进度条与剩余秒数同步。

网络请求从「每 30 秒 3 个」降到「每 300 秒 3 个」。

### 签到入口按 signType 分流

| signType | 详情页按钮 | 接口 |
|---|---|---|
| 1 / 2 扫码 | 出示签到码 | 本地不出请求，由签到员扫 |
| 3 外勤 | 定位签到 | `POST /apis/activity/signInGps` |
| 4 活动码 | 输入活动码后签到 | `GET /apis/activity/signIn/activity/code` |

### 签到员代签

- 新增 `PuActions.signInFor(activityId, uid)` / `signOutFor(activityId, uid)`；
- 代签前置判定只看签到窗口，**不再检查操作人是否报名**（签到员通常未报名）；
- 扫码页个人码卡片新增「活动 ID」输入与「给该用户签到」按钮；
- 扫到主办方活动码时按 `codeSignIn` 处理，不再把时间戳当 uid。

### 验证

- `PuPersonalCodeVectorTest`：用独立实现生成的参考向量逐字节校验个人码；验证换码只改时间戳。
- `PuEntryCatalogTest`：断言第二课堂恰好两个入口，且旧入口已消失。
- `:app:testDebugUnitTest` 全量通过。
- `:app:assembleDebug` 构建通过，已安装到 MuMu。
