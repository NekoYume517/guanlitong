# 已验证 HTTP 接口

基址：`http://sdgl.sportsyun.cn/`。所有已验证数据端点都需要先登录并携带内存中的 `JSESSIONID`；数据响应是 HTML 表格，而非 JSON。

## 1. 学生登录

1. `GET /index.jsp` 初始化会话。
2. 读取隐藏字段 `loginflag`。2026-11-28 至 2026-11-29 多次实测为 `0`。
3. `POST /servlet/adminservlet`，`Content-Type: application/x-www-form-urlencoded`：

| 字段 | 值 |
| --- | --- |
| `operType` | `911` |
| `loginflag` | `0` |
| `loginType` | `0` |
| `userName` | 学生账号 |
| `passwd` | 学生密码 |

成功的 HTTP 200 响应包含 `/student/common/head.jsp` 和 `/student/common/left1.jsp` 框架；登录失败或过期会返回错误页。不要用是否 200 判定成功。

`loginflag=1` 页面另有 RSA 公钥与加密函数，但本次未触发、未实现。密码采用当前 `loginflag=0` 对应的表单提交，站点是明文 HTTP。

## 2. 本次成绩

`GET /student/queryHealthInfo.jsp`

```json
{
  "source": "student/queryHealthInfo.jsp",
  "total": {"bonus": "0", "deduction": null, "total_score": "71.4", "grade": "及格"},
  "items": [
    {"name": "1000米跑", "raw_score": "4.03", "score": "14.0", "level": "及格"}
  ]
}
```

`items` 为身高、体重、肺活量、50 米、跳远、耐力跑、体前屈、力量项目和左右视力，共 10 项；具体顺序以响应为准。`deduction` 为空单元格映射为 `null`，`---` 保留为字符串。不要从项目名称或评分表推断单位；`4.03` 等长跑值保持原始字符串。

## 3. 历年汇总

`GET /student/Historyhealth.jsp`

字段为 `index`、`student_id`、`name`、`gender`、`academic_year`、`total_score`、`grade`。本次实测只有 `2526` 学年一条记录，总分 67.9；本次成绩页总分 71.4，是不同端点的原值。

页面还生成了以下按学年明细入口，但脚本尚未将其纳入稳定 JSON 输出：

`/SportWeb/health_info/listdetalhistroyScore.jsp?studentNo={服务端生成标识}&gradeNo={年级编号}&sex={性别}`

其中 `studentNo` 是服务端 HTML 中给出的不透明参数，不应自行伪造；不同编码的复现未得到稳定可用响应，**不标记为已验证端点**。

## 4. 运动处方

`GET /sportPrescriptionServlet`

- `metrics.测试成绩`：身高/体重、肺活量、50 米、跳远、体前屈、耐力跑、力量项目的原值。
- `metrics.得分`：对应得分。
- `metrics.评价等级`：对应评价。
- `assessment`：锻炼建议原文。

运动处方不是成绩汇总页，不以其数据覆盖当前成绩。实测运动处方的长跑分值与当前成绩页分值不同，应分别展示或提示来源。

## 5. 评分标准

`GET /SportWeb/essential_info/health_standard/exerPFB.jsp`

该端点未登录会 302 到首页，须使用学生 Cookie。输出 `tables`：

| 键 | 内容 |
| --- | --- |
| `male` | 大学男生，20 个分值档；每个 `requirements` 按原始指标和年级映射 |
| `female` | 大学女生，20 个分值档 |
| `bmi` | 男女生低体重/正常/超重/肥胖区间及单项分数 |
| `bonus` | 引体向上、仰卧起坐、1000 米、800 米加分表 |

男女生各 20 档包含 `level`、`score` 和 `requirements`。`level` 来自网页合并单元格：优秀、良好、及格、不及格。`12年级 / 34年级` 为原页面字段名，分别对应大一/大二、大三/大四；接入时可另做展示映射。

男生/女生评分表末尾还包含 `weights` 权重，保留网页百分数值及原指标名：体重指重（BMI）15、肺活量 15、50 米跑 20、耐力跑 20、坐体前屈 10、立定跳远 10、力量项目 10。此处仅记录站点原文，不代替服务端计算成绩。

## 客户端约定

- Python 提取器保持全程只读。Android 改密使用内置 WebView 打开 `/student/modifyPassword.jsp`，只同步已有 `JSESSIONID`；密码由用户直接提交给网站，不注入或记录密码。用户确认完成后清除旧会话和旧密码，不自动判定改密成功。
- Python 提取器的 Cookie 只驻留内存；Android 复用 `AccountStore` 的 Keystore 密码存储，`JSESSIONID` 由 `Secrets` 加密后保存，不包含密码。
- 默认导出不包含身份字段，完整本地响应在 `.runtime/`。`data/discovery.json` 只保留匿名端点证据，不含个人成绩或不透明标识。
- 优先按 UTF-8 解码，失败后 GB18030，不能盲信 Content-Type。
- 老页面存在未闭合标签、孤立单元格和跨行表头，按 `td` 文本与 `rowspan/colspan` 解析；以表头校验失败提示模板变化。
- 提取中出现过一次登录 `502 Bad Gateway`，重试成功；实际客户端应设置超时和有限重试，不循环请求。
