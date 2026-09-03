#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
清空 testdb 全部表，并按序执行 db/ 下所有 V* 迁移脚本重建（含 V11 补齐的缺失表）。

用法:
  python rebuild_db.py            # 清空并重建
  python rebuild_db.py --reset-only   # 仅清空，不重建
  python rebuild_db.py --list-only    # 仅列出当前表

依赖: pymysql
"""
import os
import re
import sys
import pymysql

DB = dict(host="127.0.0.1", port=3306, user="root", password="123456",
          database="testdb", charset="utf8mb4")
DB_DIR = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "db")


def strip_comments(sql: str) -> str:
    """去掉 -- 行注释与 /* */ 块注释。"""
    sql = re.sub(r"/\*.*?\*/", "", sql, flags=re.DOTALL)
    sql = re.sub(r"--[^\n]*", "", sql)
    return sql


def split_stmts(sql: str):
    """按分号切分语句，但跳过单引号字符串内的分号（如 COMMENT '...;...'）。"""
    out = []
    buf = []
    in_str = False
    i = 0
    n = len(sql)
    while i < n:
        ch = sql[i]
        if in_str:
            buf.append(ch)
            if ch == "'":
                # 处理 '' 转义
                if i + 1 < n and sql[i + 1] == "'":
                    buf.append("'")
                    i += 2
                    continue
                in_str = False
        else:
            if ch == "'":
                in_str = True
                buf.append(ch)
            elif ch == ";":
                s = strip_comments("".join(buf)).strip()
                if s:
                    out.append(s)
                buf = []
            else:
                buf.append(ch)
        i += 1
    tail = strip_comments("".join(buf)).strip()
    if tail:
        out.append(tail)
    return out


def list_tables(conn):
    with conn.cursor() as cur:
        cur.execute("SHOW TABLES")
        return [r[0] for r in cur.fetchall()]


def drop_all(conn):
    tables = list_tables(conn)
    with conn.cursor() as cur:
        cur.execute("SET FOREIGN_KEY_CHECKS=0")
        for t in tables:
            cur.execute(f"DROP TABLE IF EXISTS `{t}`")
        cur.execute("SET FOREIGN_KEY_CHECKS=1")
    conn.commit()
    return tables


def run_migrations(conn):
    files = sorted(
        (f for f in os.listdir(DB_DIR) if re.match(r"V\d+.*\.sql$", f)),
        key=lambda f: int(re.match(r"V(\d+)", f).group(1)),
    )
    executed = []
    for f in files:
        path = os.path.join(DB_DIR, f)
        with open(path, "r", encoding="utf-8") as fh:
            text = fh.read()
        stmts = split_stmts(text)
        with conn.cursor() as cur:
            for st in stmts:
                cur.execute(st)
        conn.commit()
        executed.append((f, len(stmts)))
    return executed


def main():
    mode = sys.argv[1] if len(sys.argv) > 1 else ""
    conn = pymysql.connect(**DB)
    try:
        if mode == "--list-only":
            print("当前表:", list_tables(conn))
            return
        before = list_tables(conn)
        print(f"== 执行前表数: {len(before)} ==")
        if before:
            print("   ", ", ".join(before))

        if mode != "--reset-only":
            dropped = drop_all(conn)
            print(f"== 已清空 {len(dropped)} 张表 ==")
            exe = run_migrations(conn)
            print("== 已执行迁移 ==")
            for f, n in exe:
                print(f"   {f}  ({n} 条语句)")
            after = list_tables(conn)
            print(f"== 重建后表数: {len(after)} ==")
            print("   ", ", ".join(after))
        else:
            drop_all(conn)
            print("== 仅清空完成 ==")
    finally:
        conn.close()


if __name__ == "__main__":
    main()
