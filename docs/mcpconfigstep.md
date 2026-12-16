# IBM Tutorials MCP Server 完整搭建与接入指南

> 环境：Windows + Python 3.11 + TRAE
> 目标：从零搭起一个能查 IBM 官方教程的 MCP 服务，并让 TRAE 以及你自己的 Python 程序都能调用它。
> 本文档面向新手，术语都会用大白话解释。

---

## 目录

- [第 0 章 三分钟看懂全局](#第-0-章-三分钟看懂全局)
- [第 1 章 术语先修课（新手必读）](#第-1-章-术语先修课新手必读)
- [第 2 章 搭建环境](#第-2-章-搭建环境)
- [第 3 章 编写 server.py 的核心要点](#第-3-章-编写-serverpy-的核心要点)
- [第 4 章 接入 TRAE（重点）](#第-4-章-接入-trae重点)
- [第 5 章 本地网页调试（MCP Inspector）](#第-5-章-本地网页调试mcp-inspector)
- [第 6 章 三种进阶调用方式（A / B / C）](#第-6-章-三种进阶调用方式a--b--c)
- [第 7 章 其他语言的应用怎么调用（Java / Node / Go ...）](#第-7-章-其他语言的应用怎么调用java--node--go-)
- [第 8 章 协议版本要不要升级？（思考评估，暂不落地）](#第-8-章-协议版本要不要升级思考评估暂不落地)
- [第 9 章 常见坑与排错表](#第-9-章-常见坑与排错表)
- [第 10 章 项目文件结构](#第-10-章-项目文件结构)

---

## 第 0 章 三分钟看懂全局

一句话：**你写了一个 Python 函数 `search_ibmtutorials`，把它"包装"成 MCP 工具，然后各种 AI 客户端就能像调用插件一样调用它。**

四种使用方式，先看这张对比表，后面章节再逐个展开：

| 方式 | 谁在调用 | 是否需要改 server.py | 能否多客户端共享 | 适合场景 |
|------|----------|---------------------|-----------------|---------|
| **接入 TRAE** | TRAE 编辑器 | 否 | 否（stdio 私有管道） | 日常在对话框里让 AI 帮你查教程 |
| **方式 A：stdio 客户端** | 你自己的 Python 应用 | 否 | 否（每客户端一个子进程） | 自己的脚本要复用这个工具 |
| **方式 B：直接 import** | 你自己的 Python 代码 | 否 | 不适用（同进程调用） | 只想要那段检索逻辑，不需要 MCP 协议 |
| **方式 C：HTTP 常驻服务** | 任意 HTTP 客户端 | 是（换成 HTTP 版入口） | **是**（一个实例多人用） | 做成内部服务，给多个程序/多人共用 |

**换语言也能调**：MCP 是语言无关协议，Java / Node / Go 等应用同样可以接（stdio 或 HTTP），详见[第 7 章](#第-7-章-其他语言的应用怎么调用java--node--go-)。

**协议版本**：当前协商结果是 `2025-11-25`，已是"握手协议"内最新版。要不要升到支持新无状态协议（`2026-07-28`）的 `mcp 2.x`，详见[第 8 章](#第-8-章-协议版本要不要升级思考评估暂不落地)（结论：暂不升级）。

---

## 第 1 章 术语先修课（新手必读）

### 1.1 MCP 是什么

**MCP = Model Context Protocol（模型上下文协议）**。

可以把它理解成 **"AI 世界的 USB 接口标准"**：
- 以前每个 AI 工具想接外部能力，都得自己写一套私有对接代码；
- MCP 规定了统一插口，只要你的服务按这个标准做，任何支持 MCP 的 AI 客户端都能插上就用。

它不神秘，本质就是一套 **JSON 报文格式约定**。

### 1.2 三个角色：Host / Client / Server

这是最容易混淆的地方，用"打电话"来类比：

| 角色 | 类比 | 在你项目里是谁 | 职责 |
|------|------|---------------|------|
| **Host（宿主）** | 你本人 | TRAE 编辑器 | 最终用户交互的界面，决定"要不要调用工具" |
| **Client（客户端）** | 你手里的手机 | TRAE 内部的连接器 | 真正负责和服务端建立连接、收发报文 |
| **Server（服务端）** | 电话那头的人 | 你的 `server.py` | 提供能力（这里是"查教程"） |

关键点：**Client 不是模型，也不是你。** 它是 Host 程序内部的一个组件。所以"是不是只有 AI 能调用这个 MCP"这个说法本身不准确 —— 真正持有连接的是 Host 里的 Client。

一个 Host 里可以同时有多个 Client，每个 Client 连一个 Server。

### 1.3 Tool（工具）是什么

在 `server.py` 里，一个被 `@mcp.tool()` 装饰的函数就是一个 **Tool**。

它对外暴露三样东西，AI 靠这三样学会怎么用它：
1. **名字**：`search_ibmtutorials`
2. **参数**：`query: str`（类型注解会被自动解析成参数说明）
3. **说明**：函数的 docstring（文档字符串），告诉 AI"这个工具干什么用"

所以写工具时**类型注解和 docstring 不是可选的注释，而是协议的一部分**，缺了 AI 就可能不会正确调用。

### 1.4 传输方式（Transport）：stdio / SSE / HTTP

这是本文档的核心概念。**"传输方式"决定了 Server 怎么和 Client 说话**，也直接决定了"能不能被多个程序同时用"。

SDK 支持三种（实测 mcp 1.30.0 的 `mcp.run()` 签名：`transport: 'stdio' | 'sse' | 'streamable-http'`）：

#### （1）stdio（标准输入输出）—— 默认方式

- **原理**：Client 自己 `fork`（启动）一个子进程跑 `server.py`，然后把子进程的 **stdin（标准输入）/ stdout（标准输出）** 当作双向通信管道。
- **类比**：两个人用一根只有你俩能用的对讲机线，线是私有的。
- **特点**：
  - 管道是**父子进程私有**的，所以**一个 stdio 实例只能服务一个客户端**
  - 不需要端口、不需要网络，最安全（不对外开放）
  - 进程生命周期 = 父进程生命周期（Host 一关，服务就没了）
- **这就是为什么"看起来只有 TRAE 能调用它"** —— 不是权限问题，是管道所有权问题。

#### （2）SSE（Server-Sent Events）—— 较旧的 HTTP 流式方式

- **原理**：服务端监听端口，通过 HTTP 长连接把消息"推"给客户端，默认路径 `/sse`。
- **特点**：能跨进程、跨机器；但属于早期方案，MCP 官方现在更推荐下面的 streamable-http。

#### （3）streamable-http（可流式 HTTP）—— 推荐的网络方式

- **原理**：服务端用 Uvicorn 起一个真正的 HTTP 服务，所有请求都打到**同一个端点**（默认 `/mcp`）。
- **实测默认值**：`host=127.0.0.1`、`port=8000`、`streamable_http_path=/mcp`
- **特点**：
  - **一个常驻进程可被多个客户端并发连接**（实测 3 个客户端同时连同一个实例全部成功）
  - 需要自己让服务长期运行（终端启动或做成系统服务）
  - 如果 `host` 写成 `0.0.0.0`，同一局域网的人都能访问 —— 而当前服务**没有任何鉴权**，请慎用

### 1.5 JSON-RPC 是什么

MCP 报文用的格式。你不用手写，SDK 全帮你封装了。知道"底层是 JSON 请求/响应"就够了。

---

## 第 2 章 搭建环境

> 在 Windows CMD 中执行。注意 Windows 下统一用 `python` 而不是 `python3`。

### 2.1 创建虚拟环境

```cmd
D:
cd D:\ibmtutorialmcpserver
python -m venv venv
```

### 2.2 激活虚拟环境

```cmd
venv\Scripts\activate
```

不同终端激活命令不同，别搞混：

| 终端 | 激活命令 |
|------|---------|
| CMD | `venv\Scripts\activate` |
| PowerShell | `.\venv\Scripts\Activate.ps1` |
| Git Bash | `source venv/bin/activate` |

激活成功的标志：命令行前面出现 `(venv)` 前缀。

### 2.3 安装依赖

```cmd
pip install "mcp[cli]<2" requests
```

**关键避坑**：默认会装到 mcp 2.x / fastmcp 4.x，它们重命名了核心类，会导致主流编辑器识别不到工具。**锁定 `mcp<2`（v1 稳定版）兼容性最佳**。本项目实测版本：`mcp 1.30.0`。

---

## 第 3 章 编写 server.py 的核心要点

在 `D:\ibmtutorialmcpserver\server.py` 中，注意这 5 个关键点：

1. **导入路径与实例化**：用兼容路径 `from mcp.server.fastmcp import FastMCP`，实例化 `mcp = FastMCP("IBM Tutorials")`。

2. **工具装饰器规范**：函数上方必须用**带括号**的装饰器 `@mcp.tool()`，并保留完整类型注解（`query: str -> str`）和 docstring。

3. **数据源**：原教程里的 GitHub 旧 JSON 链接已失效（404）。改用 GitHub 官方搜索 API，并在请求头加 `"User-Agent": "IBM-Tutorial-MCP-Server"` 降低限流概率。

4. **检索范围收敛到 IBM 官方**：查询词拼成 `f"{query} org:IBM"`。`org:IBM` 是 GitHub 搜索限定符，只返回 IBM 官方组织下的仓库，能过滤掉大量第三方噪音。
   > 为什么不加 `tutorial` 这个词？实测 `kubernetes tutorial org:IBM` 只命中 3 条，过度收窄；而只用 `org:IBM` 时 `kubernetes deployment` 命中 22 条，前 5 条全是官方教程/示例。

5. **传输模式**：文件末尾 `mcp.run()` 默认走 **stdio**。想让别人用 HTTP 接，见第 6 章方式 C（用独立入口文件，不改本文件）。

---

## 第 4 章 接入 TRAE（重点）

### 4.1 先理解：为什么不用 VS Code 原生 `.vscode/mcp.json`

VS Code 原生 MCP 配置强依赖已登录开通的 **GitHub Copilot 运行时**，未开通会报：
```
Cannot start an MCP server before the session runtime has been created
```

所以**不要在 TRAE 里依赖 `.vscode/mcp.json`**，改用 TRAE 自己的 MCP 配置面板。

> 补充：本项目 `.vscode/mcp.json` 里确实还残留一条 `"type": "http"` + `"url": "http://127.0.0.1:8000/mcp"` 的配置。**它是无效的** —— 因为 `server.py` 一直跑在 stdio 模式，8000 端口根本没有进程监听。这条配置只有在你按第 6 章方式 C 改成 HTTP 常驻服务后才会"活"过来。平时可以忽略或删除。

### 4.2 在 TRAE 中添加 MCP 服务（分步操作）

**第 1 步：打开 MCP 配置面板**

在 TRAE 中进入 MCP 设置面板（侧边栏的 MCP 入口，或"设置 → MCP"），选择**手动添加 / 手动配置（Manual）**。

**第 2 步：填写标准 `mcpServers` 配置**

把下面的 JSON 粘进去。注意最外层键名必须是 `mcpServers`：

```json
{
  "mcpServers": {
    "IBM Tutorials": {
      "command": "D:\\ibmtutorialmcpserver\\venv\\Scripts\\python.exe",
      "args": ["D:\\ibmtutorialmcpserver\\server.py"]
    }
  }
}
```

三个字段的含义：

| 字段 | 含义 | 注意 |
|------|------|------|
| `command` | 用什么程序启动服务 | **必须写 venv 里的 python.exe 绝对路径**，别写 `python`（会用到系统解释器，可能缺包） |
| `args` | 传给它的参数 | 就是 `server.py` 的绝对路径 |
| （不要加）`url` / `type` | 这些是 HTTP 模式的字段 | **stdio 模式下不要混入**，否则会连不上 |

> Windows 路径里的反斜杠在 JSON 中要写成双反斜杠 `\\`，这是 JSON 转义规则，少写一个会解析失败。

**第 3 步：保存并刷新**

保存后刷新 MCP 列表，展开 `IBM Tutorials`，应该能看到工具 `search_ibmtutorials`。

**第 4 步：在对话框里调用**

切换到 **Builder / Agent 模式**，直接自然语言提问，例如：
> 帮我用 IBM Tutorials 查一下关于 Kubernetes 部署的官方教程。

AI 会自动触发工具调用。

### 4.3 修改代码后如何生效（重要）

**stdio 模式的 MCP 服务不会自动热重载。** 改完 `server.py` 必须：

1. 在 TRAE 的 MCP 面板里，对 `IBM Tutorials` 点击 **重启 / Reload**（或关闭开关再打开）；
2. 重启后再提问验证。

**为什么不能让终端里手动启动来代替？**
stdio 服务是由 Host **自己 fork 子进程并接管 stdin/stdout 管道**的。你在终端里手动 `python server.py`，管道连的是终端而不是 TRAE，服务对 TRAE 依然不可用。所以这一步只能由 TRAE 面板重启完成。

### 4.4 关于"进程看起来有两个"

用任务管理器或 `Get-Process` 看时，可能看到**两个** `python.exe` 都在跑 `server.py`：

```
Code.exe (TRAE 宿主)
  └─ venv\Scripts\python.exe server.py        ← 启动器
       └─ Python311\python.exe server.py      ← 真正加载代码的解释器
```

**这不是重复实例，而是 Windows venv 的"启动器重定向"链**：venv 里的 `python.exe` 只是个小启动器，它会再调起基础解释器。两者创建时间相同、父子关系明确，本质是同一个服务。**不要误杀其中一个**，否则整条链都会断。

---

## 第 5 章 本地网页调试（MCP Inspector）

不想动编辑器、想快速验证工具是否正常，用官方网页调试台：

### 5.1 启动调试器

```cmd
npx @modelcontextprotocol/inspector D:\ibmtutorialmcpserver\venv\Scripts\python.exe D:\ibmtutorialmcpserver\server.py
```

**要点**：直接指向 venv 里的 `python.exe`，避免 `uv` 临时环境缺包。

### 5.2 打开调试页面

复制终端打印出的**完整带 Token 链接**，在浏览器的**无痕/隐私窗口**（Ctrl+Shift+N）中打开 —— 避免本地旧 Token 缓存触发 403。

### 5.3 连接并运行

1. 点击 `python.exe` 卡片的开关，等状态变绿（Connected）；
2. 进入卡片 → 选 **Tools** → 选 `search_ibmtutorials`；
3. 输入关键词（如 `Kubernetes deployment`、`watsonx`、`RAG`），点运行。

> 每次修改保存 `server.py` 后，需在网页上**关闭再开启**连接开关，才会加载最新代码（同样是 stdio 不热重载的问题）。

---

## 第 6 章 三种进阶调用方式（A / B / C）

这一章解决一个问题：**"除了 TRAE，我自己的 Python 程序能不能调用这个 MCP？"**

答案是**能**。代码已实现在 `clients\` 目录下，四个文件（A / B / C 服务端 / C 客户端）全部实测通过。

### 方式 A：stdio 客户端（推荐给自己的应用用）

**思路**：你的 Python 应用作为 Client，**自己拉起一个 `server.py` 子进程**，通过 stdio 管道通信。和 TRAE 那个实例**完全隔离、互不干扰**。

**文件**：`clients\method_a_stdio_client.py`

核心代码结构：

```python
import asyncio
import sys
from pathlib import Path

from mcp import ClientSession
from mcp.client.stdio import StdioServerParameters, stdio_client

SERVER_DIR = Path(__file__).resolve().parent.parent
SERVER_SCRIPT = SERVER_DIR / "server.py"

async def main(query: str = "Kubernetes deployment") -> None:
    params = StdioServerParameters(
        command=sys.executable,
        args=[str(SERVER_SCRIPT)],
        cwd=str(SERVER_DIR),
    )

    async with stdio_client(params) as (read_stream, write_stream):
        async with ClientSession(read_stream, write_stream) as session:
            await session.initialize()
            tools = await session.list_tools()
            print("available tools:", [tool.name for tool in tools.tools])
            result = await session.call_tool("search_ibmtutorials", {"query": query})
            for item in result.content:
                print(getattr(item, "text", item))

if __name__ == "__main__":
    asyncio.run(main(*sys.argv[1:]))
```

运行：

```powershell
.\venv\Scripts\python.exe .\clients\method_a_stdio_client.py "Kubernetes deployment"
```

**实测输出**：
```
available tools: ['search_ibmtutorials']
Found 5 tutorial(s) matching 'Kubernetes deployment':
...
```

**设计要点**：
- 用 `sys.executable`（当前解释器路径）而不是硬编码路径，换 venv 不会失效；
- 传 `cwd=SERVER_DIR` 保证相对路径行为一致；
- **每个客户端一个独立进程**，进程随你的应用退出而结束。

### 方式 B：直接 import（最轻量，绕过协议）

**思路**：MCP 只是协议外壳，`search_ibmtutorials` 本质就是个**普通 Python 函数**。直接 import 就行。

**文件**：`clients\method_b_direct_import.py`

```python
import sys
from pathlib import Path

SERVER_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(SERVER_DIR))

from server import search_ibmtutorials

if __name__ == "__main__":
    query = sys.argv[1] if len(sys.argv) > 1 else "Kubernetes deployment"
    print(search_ibmtutorials(query))
```

运行：

```powershell
.\venv\Scripts\python.exe .\clients\method_b_direct_import.py "Kubernetes deployment"
```

**关键理解**：`server.py` 在**被 import 时**就会执行 `mcp = FastMCP(...)` 并注册工具，但 `mcp.run()` 在 `if __name__ == "__main__":` 保护下**不会执行**。所以 import 是安全的，不会意外启动服务。代价是每次调用都会白白构造一个 FastMCP 对象（无副作用，可忽略）。

**适合**：纯脚本、批处理，不需要 MCP 协议和工具发现机制，只想复用检索逻辑。注意这是**同进程调用，完全不走 MCP**。

### 方式 C：HTTP 常驻服务（多客户端共享）

**思路**：把服务改成 `streamable-http`，起一个常驻进程，**任何客户端都能通过网络连**。

这里用**两个文件**：服务端 + 客户端，且**不改原 `server.py`**。

**服务端**：`clients\method_c_http_server.py`

```python
import sys
from pathlib import Path

SERVER_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(SERVER_DIR))

from mcp.server.fastmcp import FastMCP
from server import search_ibmtutorials

HOST = "127.0.0.1"
PORT = 8000

mcp = FastMCP("IBM Tutorials HTTP", host=HOST, port=PORT)
mcp.add_tool(search_ibmtutorials, name="search_ibmtutorials")

if __name__ == "__main__":
    print(f"streamable-http server listening on http://{HOST}:{PORT}/mcp")
    mcp.run(transport="streamable-http")
```

**客户端**：`clients\method_c_http_client.py`

```python
import asyncio
import sys

from mcp import ClientSession
from mcp.client.streamable_http import streamablehttp_client

DEFAULT_URL = "http://127.0.0.1:8000/mcp"

async def main(url: str = DEFAULT_URL, query: str = "Kubernetes deployment") -> None:
    async with streamablehttp_client(url) as (read_stream, write_stream, _get_session_id):
        async with ClientSession(read_stream, write_stream) as session:
            await session.initialize()
            tools = await session.list_tools()
            print("available tools:", [tool.name for tool in tools.tools])
            result = await session.call_tool("search_ibmtutorials", {"query": query})
            for item in result.content:
                print(getattr(item, "text", item))

if __name__ == "__main__":
    asyncio.run(main(*sys.argv[1:]))
```

运行（**两个终端**）：

```powershell
# 终端 1：启动服务（保持运行）
.\venv\Scripts\python.exe .\clients\method_c_http_server.py

# 终端 2：调用
.\venv\Scripts\python.exe .\clients\method_c_http_client.py "http://127.0.0.1:8000/mcp" "Kubernetes deployment"
```

**实测输出（服务端）**：
```
INFO:     Uvicorn running on http://127.0.0.1:8000 (Press CTRL+C to quit)
```

**实测多客户端共享**：3 个客户端并发连同一个实例，全部成功返回 `['search_ibmtutorials']`。

**设计要点**：
- 用 `mcp.add_tool(search_ibmtutorials, ...)` **直接复用原函数**，工具 schema 完全一致（参数名、类型注解、docstring 自动转成工具描述），不用重写业务逻辑。`server.py` 仍是唯一事实来源。
- `streamablehttp_client` 返回**三个值**（读流、写流、get_session_id 函数），注意解包成三元组。
- 这个端点路径 `/mcp` 和端口 `8000` 正是 SDK 默认值，也正好对上了 `.vscode/mcp.json` 里那条原本"无效"的配置。

### 三种方式怎么选

| 你的需求 | 选哪个 |
|---------|--------|
| 只想在脚本里复用那段检索逻辑 | **方式 B**（最省事） |
| 想让自己的应用"正规地"作为 MCP 客户端调用 | **方式 A**（零改动、隔离性好） |
| 想让多个程序/多台机器共用一个常驻服务 | **方式 C**（需长期跑进程） |
| 想在 TRAE 对话框里让 AI 自动调用 | **第 4 章**（stdio 接入） |

---

## 第 7 章 其他语言的应用怎么调用（Java / Node / Go ...）

> 结论先行：**可以，而且不需要改 Python 端的任何代码。**

### 7.1 为什么换语言也能调

MCP 是**语言无关的协议**，报文是 JSON-RPC 2.0。Java 程序完全不在乎服务端是 Python 写的，就像浏览器不在乎网站后端用什么语言。

本项目服务端的实际协议信息（实测探测得到）：

```
serverInfo      : IBM Tutorials 1.30.0
protocolVersion : 2025-11-25
capabilities    : tools / prompts / resources
```

只要对方是标准 MCP 客户端，就能握手、列工具、调工具。

### 7.2 非 Python 语言只有两条路（对应第 6 章的 A / C）

| 路线 | 对应 | 需要对方语言做什么 | 需要 Python 端做什么 |
|------|------|-------------------|---------------------|
| **stdio** | 方式 A | 用进程 API 拉起 `python.exe` 子进程，走 stdin/stdout 收发 JSON-RPC | 什么都不用改 |
| **HTTP** | 方式 C | 发 HTTP 请求到 `http://127.0.0.1:8000/mcp` | 启动 `method_c_http_server.py` 常驻进程 |

**方式 B（直接 import）对非 Python 语言不可用** —— 那是同进程调用的特权，Java 没法 import 一个 `.py`。

### 7.3 推荐走 HTTP，理由很实际

1. **对方语言不用管 Python 进程的生死**。stdio 模式下 Java 得自己 fork、自己管管道、自己处理子进程退出；Java 一重启就得重拉。HTTP 模式下 Python 服务独立常驻，Java 只管发请求。
2. **一个 Python 服务能被多个实例共享**。实测 3 个客户端并发连同一实例没问题；stdio 则是"一个客户端一个子进程"。
3. **调试容易**。浏览器、curl、Postman 都能直接验证服务活着，不用先怀疑是对方的管道写错了。

stdio 的唯一优势：**不开端口、不暴露网络**，适合纯本地单进程场景。

### 7.4 Java 侧的四种实现选项

| 选项 | 坐标 / 依赖 | 特点 |
|------|------------|------|
| **官方 MCP Java SDK** | `io.modelcontextprotocol.sdk:mcp` | 最正统，Client 与 Server 两端都有，支持 stdio / SSE / streamable-http，API 风格与 Python SDK 接近（`McpClient` / `callTool`） |
| **Spring AI** | `org.springframework.ai:spring-ai-starter-mcp-client` | 若你已在用 Spring Boot，加一个 starter 即可；能把 MCP 工具**自动桥接成 Spring AI 的 `ToolCallback`**，直接交给大模型自主调用 |
| **LangChain4j** | `langchain4j-mcp` | 适合已用 LangChain4j 做 RAG / Agent 的项目 |
| **手写 HTTP** | Java 自带 `HttpClient` | 不推荐。MCP 的 HTTP 传输 = HTTP POST + JSON-RPC 报文 + SSE 流式响应，要自己处理 SSE 分帧和会话 ID |

> ⚠️ 上述依赖坐标与 API 名称会随版本变化，**具体用法请以官方文档为准**。本仓库没有 Java 环境，未做实测验证。

### 7.5 Java 走 stdio 必须处理的三个坑

即使选了 stdio，这三条是硬性的：

1. **必须持续消费 stderr**。`server.py` 的日志（`INFO Processing request of type CallToolRequest`）全部走 stderr。Java 若只读 stdout 不管 stderr，**管道缓冲区写满后子进程会阻塞卡死**。必须单独开一个线程 drain stderr。
2. **消息分帧是"一行一个 JSON"**（换行分隔的 JSON-RPC），不是 LSP 那种带 `Content-Length` 头的格式。自己实现时最容易搞错这里。
3. **Windows 上会出现两个 python 进程**（venv 启动器 + 真实解释器，见 4.4）。`ProcessBuilder` 拿到的是启动器句柄，销毁时要确保整条链都清理干净，否则残留孤儿进程。

### 7.6 还有"第四条路"：也许你根本不需要 MCP

这点值得认真考虑。这个工具的业务逻辑其实就一句话：

```python
requests.get("https://api.github.com/search/repositories",
             params={"q": f"{query} org:IBM", "per_page": 5})
```

**如果 Java 应用只是要"查 IBM 教程"这个结果，最合理的做法是让 Java 直接调 GitHub API**，连 Python 都不用起。MCP 的价值在于"让 AI 客户端自动发现并调用工具"，如果你的 Java 应用不是 AI Agent、不需要工具发现机制，那 MCP 就是纯增加的一层复杂度。

**什么时候才值得接 MCP？**

| 你的情况 | 建议 |
|---------|------|
| Java 应用里有大模型，想让模型**自己决定**调不调这个工具 | ✅ 值得接 |
| 想把工具能力**标准化**，以后 Java / Python / Node 多个应用共用一套 | ✅ 值得接 |
| 只是想在 Java 里跑一次搜索拿结果 | ❌ 不值得，直接调 GitHub API |

### 7.7 无论哪条路都逃不掉的限制：配额按 IP 共享

GitHub 未认证 Search API 配额**按出口 IP 计**（约 10 次/分钟）。Java 客户端、TRAE、你的 Python 脚本**共用同一个 IP**，配额是共同消耗的。多接一个客户端不会多一份配额，只会更快撞 403。

真要放开用，正解是给请求加 GitHub Token（`Authorization: Bearer <token>`），搜索接口配额会从 10 次/分钟提到 30 次/分钟。这需要改 `server.py` 的 `headers`。

### 7.8 推荐路径（按顺序）

1. **先决定要不要 MCP**：不是 AI Agent 就直接调 GitHub API。
2. **要接就选 HTTP**：启动 `method_c_http_server.py`，对方连 `http://127.0.0.1:8000/mcp`。
3. **第一件事是验证握手**：确认 `protocolVersion` 能协商到 `2025-11-25`（方法见 8.9），再写业务逻辑。
4. **注意安全**：当前 HTTP 服务**零鉴权**，`host` 保持 `127.0.0.1`，别改 `0.0.0.0`。

---

## 第 8 章 协议版本要不要升级？（思考评估，暂不落地）

> 本章是**评估结论，不是实施记录**。按你的要求，代码暂未改动。

### 8.1 先搞清事实：当前到底是什么版本

这里有个容易混淆的点：**"SDK 版本"和"协议版本"是两个不同的东西**。

- **SDK 版本** = 你 `pip install` 的包版本，当前 `mcp 1.30.0`
- **协议版本** = 客户端与服务端握手时协商的规范版本，当前 `2025-11-25`

`server.py` 里**没有写任何协议版本号**，它只写 `mcp.run()`。协议版本是 SDK 内部根据双方支持列表自动协商出来的 —— 也就是说，**升级协议版本的本质是升级 SDK**，而不是改 `server.py`。

实测当前 SDK 支持的协议列表（读 `venv\Lib\site-packages\mcp\shared\version.py`）：

```python
SUPPORTED_PROTOCOL_VERSIONS = ["2024-11-05", "2025-03-26", "2025-06-18", "2025-11-25"]
LATEST_PROTOCOL_VERSION     = "2025-11-25"
DEFAULT_NEGOTIATED_VERSION  = "2025-03-26"
```

### 8.2 版本全景：最新的协议版本其实已经"换时代"了

我下载了 PyPI 上最新的 `mcp 2.3.0` 与 `mcp-types 2.3.0`，直接解开 wheel 查看其版本注册表（`mcp_types/version.py`），得到确切事实：

```python
KNOWN_PROTOCOL_VERSIONS = (
    "2024-11-05", "2025-03-26", "2025-06-18", "2025-11-25", "2026-07-28",
)
HANDSHAKE_PROTOCOL_VERSIONS = (
    "2024-11-05", "2025-03-26", "2025-06-18", "2025-11-25",
)
MODERN_PROTOCOL_VERSIONS = ("2026-07-28",)
LATEST_HANDSHAKE_VERSION = "2025-11-25"
LATEST_MODERN_VERSION    = "2026-07-28"
```

这段代码揭示了关键信息 —— 协议被分成了**两个时代**：

| 类别 | 版本 | 含义 |
|------|------|------|
| **握手协议**（HANDSHAKE） | 2024-11-05 ~ 2025-11-25 | 老范式：客户端先发 `initialize` 建会话，服务端记住 session，后续请求挂在这个会话上 |
| **现代协议**（MODERN） | **2026-07-28** | 新范式：**无状态**，每个请求自带完整上下文信封，不需要 `initialize`、不需要记住 session |

所以：

- **我们现在用的 `2025-11-25`，已经是"握手协议"里的最新版了** —— 在旧范式内，我们没有落后。
- `2026-07-28` 不是"2025-11-25 的小幅更新"，而是**范式切换**（有状态 → 无状态）。
- `mcp 1.30.0` **完全不认识 `2026-07-28`**，它的支持列表里根本没有这个版本号。

### 8.3 新协议（2026-07-28）到底好在哪

无状态设计主要解决的是**水平扩展**问题：

| 有状态（2025-11-25） | 无状态（2026-07-28） |
|---------------------|---------------------|
| 会话绑定在某个服务实例的内存里 | 每个请求自包含，任意实例都能处理 |
| 多实例部署需要**会话粘滞**（sticky session）或共享会话存储 | 可直接放在负载均衡后面随便轮询 |
| 断线后恢复依赖会话状态 | 天然支持重试、幂等 |
| 单机开发够用 | 更适合网关化、Serverless、多副本 |

对我们这个项目来说，**这些优势一条都用不上** —— 单机、单用户、每次调用无上下文、结果无状态。

### 8.4 升级的代价：2.x 是破坏性变更（有确凿证据）

这是最关键的发现。`mcp 2.x` **不是无缝升级**。我解开了 `mcp-2.3.0` 的 wheel，`mcp/server/fastmcp.py` 这个文件的内容竟然是**一段故意抛错的说明**：

```python
"""Removed in mcp 2: `FastMCP` is now `mcp.server.mcpserver.MCPServer`.

This module has no API. Importing it, or anything below it, raises
`ModuleNotFoundError` with a message that points at the migration guide.
"""
raise ModuleNotFoundError(
    "No module named 'mcp.server.fastmcp'. This is mcp 2.x, where FastMCP was renamed to MCPServer "
    "(from mcp.server.mcpserver import MCPServer) and other APIs changed; see the migration guide at "
    "https://py.sdk.modelcontextprotocol.io/v2/migration/#fastmcp-renamed-to-mcpserver "
    "or pin 'mcp<2' to keep running v1 code."
)
```

也就是说，**只要升级到 2.x，`server.py` 第一行 `from mcp.server.fastmcp import FastMCP` 就会直接报 `ModuleNotFoundError`**。必须改：

| v1（当前） | v2（升级后） |
|-----------|-------------|
| `from mcp.server.fastmcp import FastMCP` | `from mcp.server.mcpserver import MCPServer` |
| `mcp = FastMCP("IBM Tutorials")` | `mcp = MCPServer("IBM Tutorials")` |
| `@mcp.tool()` | `@mcp.tool()`（保留） |
| `mcp.add_tool(...)` | `mcp.add_tool(...)`（保留） |
| `mcp.run(transport=...)` | `mcp.run(transport=...)`（签名一致，仍支持 `stdio` / `sse` / `streamable-http`） |

好消息是 **`run()` 和 `tool()` / `add_tool()` 的用法没变**，改动量集中在类名和导入路径上。另外 2.x 把类型定义拆成了独立分发包 `mcp-types`（`Requires-Dist: mcp-types==2.3.0`），依赖链变长了一点。

### 8.5 一个重要的好消息：2.x 向后兼容旧客户端

这点决定了"升级会不会把 TRAE 弄坏"。答案是**不会**。证据在 `mcp 2.3.0` 的 `mcp/server/runner.py`：

```python
negotiated = requested if requested in HANDSHAKE_PROTOCOL_VERSIONS else LATEST_HANDSHAKE_VERSION
```

含义：**旧客户端发 `initialize` 请求时，2.x 服务端会自动回退到 `2025-11-25` 握手流程**。同时 `mcp/client/_probe.py` 里有 `server/discover` 探测 + 失败回退逻辑，客户端也会自动降级。

所以升级后：
- TRAE（旧客户端）→ 照常走 `2025-11-25` 握手，**功能不变**
- 支持新协议的客户端 → 走 `2026-07-28` 无状态流程，**享受新特性**

### 8.6 决策：**暂不升级**

综合收益与代价，结论是**保持 `mcp<2`**：

| 维度 | 评估 |
|------|------|
| **收益** | 几乎为零。无状态、多副本、负载均衡这些好处，本项目一个都用不上 |
| **代价** | 必须改 `server.py` 的导入与类名；工具 schema 生成实现也换了一套（`func_metadata` 等），需重新验证行为；依赖链多一个包 |
| **风险** | TRAE 是否支持 `2026-07-28` 未知（虽然会回退，但多一层不确定性）；`@mcp.tool()` 的 schema 细节可能变化 |
| **现状** | `2025-11-25` 已是握手协议内最新版，**没有任何"落后"** |

一句话：**我们现在用的是"老范式的最新版"，不是"过时版本"。** 升级的收益是"用不上的能力"，代价是"必须改的代码"。

### 8.7 什么时候该升级（触发条件）

出现以下任一情况，再考虑升 `mcp 2.x`：

1. **要做多副本 / 负载均衡部署**：把 MCP 服务放到 K8s 或多台机器后面，无状态协议能省掉 sticky session。
2. **要网关化**：用 MCP 网关统一接入多个工具服务，新协议更适合网关路由。
3. **要用 Serverless**：函数计算环境没有稳定内存保存 session，无状态是刚需。
4. **1.30.0 停止维护 / 安全补丁只在 2.x**。
5. **需要新协议新增的具体能力**（如新的 `server/discover` 探测机制、新的请求信封字段）。

### 8.8 如果将来要升级，验证清单

升级不是 `pip install -U mcp` 就完事。按这个顺序验证，每步都可回滚：

1. **先在独立 venv 里装 2.3.0**，不要直接污染当前环境。
2. **改导入与类名**：`FastMCP` → `MCPServer`（见 8.4 对照表）。
3. **确认工具 schema 未变**：用 `list_tools()` 对比升级前后的 `inputSchema`，必须完全一致。
4. **确认握手版本**：用 8.9 的脚本探测，确认返回 `2025-11-25`（对旧客户端）。
5. **确认 TRAE 仍能连接**：MCP 面板重启后，工具列表正常、调用正常。
6. **确认三个 clients 脚本仍能跑**：A / B / C 全部回归测试。
7. **确认 `mcp-types` 依赖装上了**：2.x 依赖独立包，漏装会 ImportError。
8. **确认 `.vscode/mcp.json` 与 4.1 的说明仍然成立**。

### 8.9 附：协议版本探测脚本（可随时验证）

不改任何代码，只确认"双方能协商到什么版本"：

```powershell
.\venv\Scripts\python.exe -c "
import asyncio, sys
from mcp import ClientSession
from mcp.client.stdio import stdio_client, StdioServerParameters
async def main():
    p = StdioServerParameters(command=sys.executable, args=['server.py'], cwd='.')
    async with stdio_client(p) as (r, w):
        async with ClientSession(r, w) as s:
            init = await s.initialize()
            print('server:', init.serverInfo.name, init.serverInfo.version)
            print('protocol:', init.protocolVersion)
asyncio.run(main())
"
```

预期输出（当前环境）：

```
server: IBM Tutorials 1.30.0
protocol: 2025-11-25
```

---

## 第 9 章 常见坑与排错表

| 现象 | 原因 | 解决 |
|------|------|------|
| 编辑器报 `Cannot start an MCP server before the session runtime has been created` | 用了 VS Code 原生 `.vscode/mcp.json`，依赖 Copilot 运行时 | 改用 TRAE 自己的 MCP 面板 + `mcpServers` 配置 |
| 改了 `server.py` 但行为没变 | stdio 不热重载 | 在 MCP 面板点重启 / Reload |
| 工具列表里看不到 `search_ibmtutorials` | mcp 装成了 2.x，类名变了 | 重装 `pip install "mcp[cli]<2"` |
| 报 `Rate Limit Exceeded` / 403 | GitHub 未认证 Search API 配额耗尽（约 10 次/分钟，按 IP 计） | 等 60 秒重试；多个客户端共用同一出口 IP，配额是共享消耗的 |
| 报 `Not connected` | MCP 服务进程没在跑 | 在面板重启服务 |
| 方式 A 在 PowerShell 里退出码 -1 | 用了 `2>&1` 合并流 + `Select-Object -First` 提前关管道（服务端日志走 stderr） | 不加 `2>&1` 即可，实际调用是成功的 |
| HTTP 方式连不上 `127.0.0.1:8000` | 服务没启动，或仍跑在 stdio 模式 | 先起 `method_c_http_server.py`，确认端口监听 |
| 看到两个 `python.exe` 跑 `server.py` | venv 启动器重定向链，正常现象 | 不要误杀，是同一个服务 |
| JSON 配置解析失败 | Windows 路径反斜杠未转义 | 写成 `D:\\ibmtutorialmcpserver\\...` |

---

## 第 10 章 项目文件结构

```
d:\ibmtutorialmcpserver\
├── server.py                          # MCP 服务本体（stdio 模式，TRAE 用这个）
├── mcpconfigstep.md                   # 本文档
├── .vscode\
│   └── mcp.json                       # 残留的 http 配置，stdio 下无效（见 4.1）
├── clients\                           # 三种进阶调用方式
│   ├── method_a_stdio_client.py       # 方式 A：stdio 客户端
│   ├── method_b_direct_import.py      # 方式 B：直接 import
│   ├── method_c_http_server.py        # 方式 C：HTTP 服务端
│   └── method_c_http_client.py        # 方式 C：HTTP 客户端
└── venv\                              # 虚拟环境
```

---

## 附：一句话总结

- **stdio** 是"私有对讲机线"，一对一，最安全，TRAE 默认用它；
- **HTTP（streamable-http）** 是"公开电话线"，一对多，需要常驻进程；
- **Client** 是 Host 内部的连接器，不是模型、也不是你；
- 想让别的程序调用，**不必改 `server.py`**（方式 A/B），只有想多客户端共享才需要换成 HTTP 入口（方式 C）；
- **换语言（Java / Node / Go）同样能调**，MCP 是语言无关协议，走 stdio 或 HTTP 即可（第 7 章）；
- **协议版本**由 SDK 决定而非 `server.py`，当前 `2025-11-25` 已是握手协议最新版，**暂无升级必要**（第 8 章）。