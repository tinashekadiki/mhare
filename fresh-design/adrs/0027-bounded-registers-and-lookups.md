# ADR 0027. Server-side registers, search and lookups

Author: Tinashe K

Status: Accepted

## Decision

All eMhare portals and services must keep the amount of data returned by an interactive request bounded as the institution grows. Never download an entire database collection to populate a dashboard, table, filter, search field or dropdown. This applies to internal HTTP clients too. A client must never loop over pages to reconstruct a whole collection.

The owning service provides dedicated register, detail, summary and lookup endpoints through the gateway. Apply permissions, ownership, deletion state, parent scope, search and column filters in the database before counting and paging. Sort using an allowlist of visible fields and a stable unique tie-breaker. Use a default of 25 records, a hard maximum of 100 and a zero-based page index. Return the filtered total or a continuation indicator. Invalid fields and page bounds must fail explicitly. A page can be empty without losing its total.

Dashboards request aggregate counts. Detail views request the selected record by identifier and independently page related collections. A register fetches one page per interaction. Reset to page one when scope, search, filters or sorting change. Never apply a local filter or sort to only the visible page. A backend error must be visible and retryable.

Database-backed selectors search the backend within the eligible scope. Debounce text input, discard stale responses and fetch only matching options with the minimum fields needed for display. Preserve selected values by identifier across searches and edits. Bound initial suggestions and subsequent pages. Local options are appropriate for fixed enumerations and local controls. Local tables are appropriate for a bounded input such as an import preview. Exports use dedicated reporting or streaming jobs, never a browser-side collection of all pages.

## Consequences

The academic overview previously included programmes, Modules and eight other collections on unrelated screens. It becomes a counts-only contract. Consumers must request their own data explicitly. Coordinate releases of changed contracts across the owning service, service clients and portals. Recheck older consumers before removing compatibility routes.

Regression tests must exercise records beyond the first page, combined search and filtering, stable sorting, rejected invalid inputs, retained selections and stale responses. Review new endpoints and dropdowns for unbounded reads, including implicit nested lists. Existing exceptions remain migration work and must not be copied into new workflows.
