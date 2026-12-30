# -*- coding: utf-8 -*-
"""把傲哈桌面-CarFileD 的开发源码导出为网页版 ChatGPT 可导入的 conversations.json。

背景：用户要把「开发源码」导入网页版 ChatGPT。ChatGPT 的「导入对话」只认它自己
导出的 conversations.json 结构（conversation 数组 + mapping 节点树 + current_node）。
所以这里把源码按文件拆成若干轮 user/assistant 消息放进一条对话：
  · user 消息 = 文件路径 + 完整源码（带 ``` 代码块），这样模型能当上下文读到；
  · assistant 消息 = 简短确认，保证角色交替、树结构合法。

为什么不用 chatgpt 官方导出再改：本机没有真实导出样本且网络不可用，按已知 schema
直接构造最稳。每个节点 parent/child 严格单向，current_node 指向最后一个 assistant 节点。
"""
import json
import os
import datetime
import hashlib

PROJECT = r"F:\AI开发\DSH\傲桌面-CarFileD"
OUT = os.path.join(PROJECT, "dist", "chatgpt_source_export", "conversations.json")

# 要导出的目录：应用源码（Java/XML/properties）+ 项目级构建脚本与核心文档。
SRC_DIRS = [
    os.path.join(PROJECT, "app", "src", "main"),
]
ROOT_FILES = [
    "AGENTS.md", "README.md", "CHANGELOG.md", "build.gradle",
    "settings.gradle", "gradle.properties", "app/build.gradle",
]
# docs 只取核心说明文档，避免把历史验证 json / 草稿 .bak 撑爆文件。
CORE_DOCS = [
    "CODEMAP.md", "PLAN.md", "DEVICE.md", "DEV-SUMMARY.md",
    "AUTO-PLAN.md", "REFERENCE-REVIEW.md", "zcode-交接.md",
]
ALLOWED_EXT = {".java", ".xml", ".properties", ".gradle", ".md"}


def collect_files():
    out = []
    for d in SRC_DIRS:
        if not os.path.isdir(d):
            continue
        for base, _dirs, files in os.walk(d):
            for name in files:
                if os.path.splitext(name)[1].lower() in ALLOWED_EXT:
                    out.append(os.path.join(base, name))
    for rel in ROOT_FILES + ["docs/" + n for n in CORE_DOCS]:
        p = os.path.join(PROJECT, rel.replace("/", os.sep))
        if os.path.isfile(p):
            out.append(p)
    return sorted(set(out), key=lambda p: os.path.relpath(p, PROJECT).lower())


def read_text(path):
    for enc in ("utf-8-sig", "utf-8", "gbk"):
        try:
            with open(path, "r", encoding=enc) as f:
                return f.read()
        except (UnicodeDecodeError, LookupError):
            continue
    with open(path, "r", encoding="utf-8", errors="replace") as f:
        return f.read()


def lang_of(path):
    ext = os.path.splitext(path)[1].lower()
    return {".java": "java", ".xml": "xml", ".md": "markdown",
            ".gradle": "groovy", ".properties": "properties"}.get(ext, "")


def main():
    files = collect_files()
    if not files:
        raise SystemExit("no files to export")

    now = datetime.datetime.now().timestamp()
    nodes = {}
    children_order = []  # 按对话顺序记录 assistant 节点 id，最后串成链
    first_file_id = [None]  # 根节点 = 第一条文件消息（用列表以便在闭包里赋值）

    def add_node(msg_id, role, text, parent):
        # 字段对齐 ChatGPT 原生导出：author/recipient/end_turn/metadata 一个不少，
        # 导入器据此识别角色与消息边界，缺字段可能被判为损坏记录。
        node = {
            "id": msg_id,
            "message": {
                "id": msg_id,
                "author": {"role": role, "name": None},
                "create_time": now,
                "update_time": now,
                "content": {"content_type": "text", "parts": [text]},
                "status": "finished_successfully",
                "end_turn": None if role == "user" else 2,
                "weight": 1.0,
                "metadata": {},
                "recipient": "all",
                "channel": None,
            },
            "parent": parent,
            "children": [],
        }
        nodes[msg_id] = node
        if parent is not None:
            nodes[parent]["children"].append(msg_id)
        return msg_id

    # 开场白并入第一条文件消息，避免「两条连续 user」让导入器判成异常对话。
    intro = (
        "以下是 Android 项目「傲哈桌面-CarFileD」的完整开发源码与核心文档。"
        "包名 aomcarfiled，目标机为 2G 内存老车机。"
        "我会按文件逐个发送，请把它当作代码上下文材料阅读，不要修改文件。\n\n"
    )
    parent = None

    for idx, path in enumerate(files, 1):
        rel = os.path.relpath(path, PROJECT).replace("\\", "/")
        content = read_text(path)
        fence = "```" + lang_of(path)
        head = intro if idx == 1 else ""
        body = head + "文件 %d/%d：%s\n\n%s\n%s\n```" % (idx, len(files), rel, fence, content)
        uid = hashlib.md5(("u:" + rel).encode("utf-8")).hexdigest()
        uid = uid[:8] + "-" + uid[8:12] + "-" + "4" + uid[13:16] + "-" + "8" + uid[17:20] + "-" + uid[20:32]
        aid = hashlib.md5(("a:" + rel).encode("utf-8")).hexdigest()
        aid = aid[:8] + "-" + aid[8:12] + "-" + "4" + aid[13:16] + "-" + "8" + aid[17:20] + "-" + aid[20:32]
        add_node(uid, "user", body, parent)
        if first_file_id[0] is None:
            first_file_id[0] = uid
        end = add_node(aid, "assistant", "已接收：" + rel, uid)
        children_order.append(end)
        parent = end

    conv = {
        "title": "傲哈桌面-CarFileD 开发源码",
        "create_time": now,
        "update_time": now,
        "mapping": nodes,
        "id": "import-leghome-source-" + hashlib.md5(PROJECT.encode("utf-8")).hexdigest()[:12],
        "is_archived": False,
        "current_node": children_order[-1],
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump([conv], f, ensure_ascii=False, indent=2)

    total_chars = sum(len(n["message"]["content"]["parts"][0]) for n in nodes.values())
    print("OK files=%d nodes=%d chars=%d bytes=%d" % (
        len(files), len(nodes), total_chars, os.path.getsize(OUT)))
    print("OUT=" + OUT)


if __name__ == "__main__":
    main()
