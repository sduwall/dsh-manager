"""把 IdP schema 的菜单 DDL / 种子同步进本地库 all_tables.sql 与 IT it_bootstrap.sql。

本地库与 IT 库都由脚本全量重建，必须与 IdP schema.sql 同源：
- all_tables.sql：开发库（DROP + 重建）
- it_bootstrap.sql：集成测试库 testdb_it（与开发库零差异）

做法：直接在目标文件里插入带标记的段落，重复执行时先移除旧段落再插入，保证幂等。
"""
import io
import os
import sys

BASE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, BASE)
from extract_menu_sql import BT, load_menu_sql  # noqa: E402

BEGIN = '-- >>> MENU_TREE_BEGIN >>>'
END = '-- <<< MENU_TREE_END <<<'

ddl, seed = load_menu_sql()

block = '\n'.join([
    BEGIN,
    '-- 以下菜单树段落与 dsh-oidc-sso/src/main/resources/db/schema.sql 同源，',
    '-- 由 extract_menu_sql.py 抽取，请勿手工编辑；改动请改 IdP schema 后重新同步。',
    ddl,
    seed,
    END,
]) + '\n'


def sync(path: str, anchor: str) -> None:
    """把菜单段落插到 anchor 之后；已存在则先移除旧段落，保证可重复执行。"""
    text = io.open(path, encoding='utf-8').read()
    if BEGIN in text and END in text:
        head = text[:text.index(BEGIN)]
        tail = text[text.index(END) + len(END) + 1:]
    else:
        head, tail = text, ''
    pos = head.find(anchor)
    if pos < 0:
        raise SystemExit('anchor not found in %s: %s' % (path, anchor[:60]))
    # 锚点必须落在完整语句末尾（分号），否则会把菜单段落插进建表语句中间。
    end = head.index(';', pos) + 1
    head = head[:end] + '\n\n' + block + head[end:]
    io.open(path, 'w', encoding='utf-8', newline='\n').write(head + tail)
    print('synced %s' % os.path.basename(path))


sync(os.path.join(BASE, 'all_tables.sql'),
     'CREATE TABLE IF NOT EXISTS ' + BT + 'tbl_oidc_role_permission' + BT)
sync(os.path.join(BASE, 'it_bootstrap.sql'),
     'CREATE TABLE ' + BT + 'tbl_oidc_role_permission' + BT)
