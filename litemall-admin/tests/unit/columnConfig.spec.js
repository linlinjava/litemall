import {
  applyHiddenColumns,
  columnStorageKey,
  loadColumnConfig,
  normalizeHiddenKeys,
  saveColumnConfig
} from '@/utils/columnConfig'

const COLUMNS = [
  { key: 'id', labelKey: 'goods_list.table.id', visible: true },
  { key: 'name', labelKey: 'goods_list.table.name', visible: true },
  { key: 'detail', labelKey: 'goods_list.table.detail', visible: true }
]

describe('columnConfig', () => {
  beforeEach(() => {
    window.localStorage.clear()
  })

  afterEach(() => {
    jest.restoreAllMocks()
  })

  it('builds storage key from column key', () => {
    expect(columnStorageKey('admin:goods:list')).toBe('litemall.column-config.admin:goods:list')
  })

  it('returns null when no config is stored', () => {
    expect(loadColumnConfig('admin:goods:list')).toBeNull()
    expect(loadColumnConfig('')).toBeNull()
  })

  it('saves and loads search flag and hidden column keys', () => {
    saveColumnConfig('admin:goods:list', { search: false, hidden: ['detail', 123, null] })
    expect(loadColumnConfig('admin:goods:list')).toEqual({ search: false, hidden: ['detail'] })
  })

  it('defaults search to true and tolerates malformed stored value', () => {
    window.localStorage.setItem(columnStorageKey('admin:goods:list'), '{not-json')
    expect(loadColumnConfig('admin:goods:list')).toBeNull()

    window.localStorage.setItem(columnStorageKey('admin:goods:list'), JSON.stringify({ hidden: 'detail' }))
    expect(loadColumnConfig('admin:goods:list')).toEqual({ search: true, hidden: [] })
  })

  it('ignores storage failures when saving', () => {
    jest.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('quota exceeded')
    })
    expect(() => saveColumnConfig('admin:goods:list', { search: true, hidden: [] })).not.toThrow()
    expect(() => saveColumnConfig('', { search: true, hidden: [] })).not.toThrow()
  })

  it('drops hidden keys that are not defined in columns', () => {
    expect(normalizeHiddenKeys(COLUMNS, ['detail', 'removed', 'name'])).toEqual(['detail', 'name'])
    expect(normalizeHiddenKeys(COLUMNS, undefined)).toEqual([])
  })

  it('applies hidden keys to column visibility and restores visible columns', () => {
    const columns = COLUMNS.map(col => Object.assign({}, col))
    const normalized = applyHiddenColumns(columns, ['detail'])
    expect(normalized).toEqual(['detail'])
    expect(columns.map(col => col.visible)).toEqual([true, true, false])

    applyHiddenColumns(columns, [])
    expect(columns.map(col => col.visible)).toEqual([true, true, true])
  })
})
