import { useMemo, useState, type ReactNode } from 'react';
import { Search, X } from 'lucide-react';
import { cn } from '@/app/data';
import { EmptyState } from './Feedback';

export interface DataColumn<T> {
  key: string;
  header: string;
  align?: 'left' | 'center' | 'right';
  className?: string;
  render: (row: T) => ReactNode;
  sortValue?: (row: T) => string | number;
}

export interface DataTableProps<T> {
  rows: T[];
  columns: DataColumn<T>[];
  rowKey: (row: T) => string | number;
  rowClassName?: (row: T) => string | undefined;
  rowAttrs?: (row: T) => Record<string, string | number | boolean | undefined>;
  searchPlaceholder?: string;
  searchText?: (row: T) => string;
  emptyTitle?: string;
  emptyDescription?: string;
  noMatchesTitle?: string;
  caption?: string;
  className?: string;
}

export function DataTable<T>({
  rows,
  columns,
  rowKey,
  rowClassName,
  rowAttrs,
  searchPlaceholder = 'Filter table…',
  searchText,
  emptyTitle = 'No records yet',
  emptyDescription,
  noMatchesTitle = 'No matching rows',
  caption,
  className,
}: DataTableProps<T>) {
  const [query, setQuery] = useState('');
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q || !searchText) return rows;
    return rows.filter(row => searchText(row).toLowerCase().includes(q));
  }, [query, rows, searchText]);

  if (rows.length === 0) {
    return <EmptyState title={emptyTitle} description={emptyDescription} compact />;
  }

  return (
    <div className={cn('iv-table-shell', className)}>
      {searchText && (
        <div className="table-search">
          <label>
            <Search size={16} aria-hidden />
            <input
              type="search"
              aria-label={searchPlaceholder}
              placeholder={searchPlaceholder}
              value={query}
              onChange={e => setQuery(e.target.value)}
            />
            {query && (
              <button
                type="button"
                className="iv-search-clear"
                aria-label="Clear filter"
                onClick={() => setQuery('')}
              >
                <X size={14} aria-hidden />
              </button>
            )}
          </label>
          <small role="status">{filtered.length} of {rows.length} {rows.length === 1 ? 'row' : 'rows'}</small>
        </div>
      )}
      {filtered.length > 0 ? (
        <div className="tablewrap">
          <table className="iv-responsive-table">
            {caption && <caption className="sr-only">{caption}</caption>}
            <thead>
              <tr>
                {columns.map(col => (
                  <th
                    key={col.key}
                    className={cn(col.align && `iv-align-${col.align}`, col.className)}
                  >
                    {col.header}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {filtered.map(row => (
                <tr
                  key={rowKey(row)}
                  className={rowClassName?.(row)}
                  {...(rowAttrs?.(row) ?? {})}
                >
                  {columns.map(col => (
                    <td
                      key={col.key}
                      data-label={col.header}
                      className={cn(col.align && `iv-align-${col.align}`, col.className)}
                    >
                      {col.render(row)}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <EmptyState
          title={noMatchesTitle}
          description="Try a shorter search or clear the filter."
          compact
          action={
            <button type="button" className="secondary btn-sm" onClick={() => setQuery('')}>
              Clear filter
            </button>
          }
        />
      )}
    </div>
  );
}
