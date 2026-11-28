# 高校体质健康测试系统 API 提取

目录用于 `http://sdgl.sportsyun.cn/` 学生端纯 HTTP 数据提取，为「管院通」后续接入提供接口依据。不依赖浏览器。

**支持读取：本次体测明细、历年汇总、运动处方、男女生评分标准、BMI、指标权重与加分表。** 服务端数据端点实际返回 HTML 表格，脚本在本地将其转换为 JSON，并不是服务端原生 JSON API。

## 快速运行

HTTP 使用 Python 标准库；旧 JSP 的表格容错解析依赖 `beautifulsoup4` 和 `lxml`。

```powershell
python -m pip install -r .\sportsyun-api\requirements.txt
```

在 PowerShell 中设置临时环境变量，不把真实凭据写入文件（请输入临时账号和密码，不要复用其他系统密码）：

```powershell
$env:SPORTSYUN_USERNAME = Read-Host "学生账号"
```

```powershell
$env:SPORTSYUN_PASSWORD = Read-Host "学生密码"
```

默认导出身份字段脱敏的 JSON：

```powershell
python -I .\sportsyun-api\scripts\cli.py --username $env:SPORTSYUN_USERNAME --password $env:SPORTSYUN_PASSWORD
```

```powershell
python -I .\sportsyun-api\scripts\test_sportsyun.py
```

默认结果为 `data/latest.json`。`--full` 会把身份字段、原始 HTML 和完整结果写入 `.runtime/`，该目录由 `.gitignore` 排除；不要将其中内容提交或转发。

## 目录

- `docs/api.md`：登录协议、已验证接口、字段、限制及数据差异。
- `scripts/sportsyun.py`：内存 Cookie 会话、HTTP 客户端、HTML 表格解析。
- `scripts/cli.py`：命令行 JSON 导出。
- `scripts/test_sportsyun.py`：不访问网络的回归测试。
- `fixtures/`：去除身份信息后的原始表格样例，用于测试。
- `data/latest.json`：默认脱敏导出样例。
- `.runtime/`：本地完整响应、临时 Cookie 和调试产物，不纳入版本控制。

## 截图与在线数据核对

支持用户截图中的“体质测试成绩查询”字段：项目名称、测试成绩、分数、结论、加分、减分、体测总成绩、总结论。1000 米的 `4.03` 按网页原值保存，**不能推断为 4.03 秒**，也不擅自把其他成绩换算成秒。

同一账号在提取期间的数据有变化。截图的部分项目值及顺序与当前在线页面不同；最后在线核验为：身高 177.7、体重 59.8、肺活量 4174.0、50 米 7.1、跳远 224.0、1000 米 4.03、体前屈 5.1、引体 6.0，总分 71.4（及格）。历年汇总当时为 67.9（及格），不把它覆盖到本次总分。

字段应按项目名读取，不依赖截图中的项目顺序。评分表保留 `12年级 / 34年级` 原字段，供后续映射到大一/大二和大三/大四。

## 隐私与接入边界

- 真实账号密码、Cookie 不写入脚本、README 或版本控制；当前登录为明文 HTTP。
- 只调用当前账号的读取接口，不提交修改密码、问卷等操作。
- 登录页如把 `loginflag` 改为 `1`，会启用 RSA 分支；本次实测为 `0`，明文表单登录成功。RSA 分支尚未实现。
- 该站部分页面 Content-Type 与实际 UTF-8 字节不一致，客户端优先 UTF-8，失败后回退 GB18030。
- Android 已接入 `data/sportsyun/` 与 `ui/sportsyun/`，复用现有 Keystore 密码存储；会话 Cookie 单独加密保存。
- Android 通过内置 WebView 打开已验证入口 `/student/modifyPassword.jsp`，只同步已有 `JSESSIONID`，由用户在网页输入并提交密码；应用不注入、记录密码，也不根据网页内容推断成功。用户确认完成后清除旧会话和旧密码，再手动重新登录。
- 原始数据冲突仍按来源分别展示，当前成绩与历年汇总不相互覆盖。
