"""从 IdP schema.sql 抽取菜单 DDL 与种子，供本地库 all_tables.sql / IT it_bootstrap.sql 复用。

三处 SQL 必须同源：手工复制容易漏列或漏行，这里以 IdP schema 为唯一来源自动抽取。
"""
import io
import os

BASE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(BASE, '..', '..', '..')
SCHEMA = os.path.join(ROOT, 'dsh-oidc-sso', 'src', 'main', 'resources', 'db', 'schema.sql')

BT = chr(96)


def load_menu_sql() -> tuple:
    """返回 (ddl, seed)：建表语句与种子数据，均取自 IdP schema.sql。"""
    schema = io.open(SCHEMA, encoding='utf-8').read()
    ddl_start = schema.index('-- ===== ' + '菜单树')
    seed_start = schema.index('INSERT IGNORE INTO ' + BT + 'tbl_oidc_menu' + BT)
    ddl = schema[ddl_start:seed_start].rstrip() + '\n'
    seed = schema[schema.index('-- ===== ' + '菜单树种子'):].rstrip() + '\n'
    return ddl, seed


if __name__ == '__main__':
    import sys
    ddl, seed = load_menu_sql()
    io.open(sys.argv[1], 'w', encoding='utf-8', newline='\n').write(ddl)
    io.open(sys.argv[2], 'w', encoding='utf-8', newline='\n').write(seed)
    print('ddl lines=%d seed lines=%d' % (ddl.count('\n'), seed.count('\n')))
