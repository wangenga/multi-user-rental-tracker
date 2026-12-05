# Entity relationship diagram

```mermaid
erDiagram
    users ||--o{ listed_items : "owns (owner_id)"
    users ||--o{ rentals : "rents (renter_id)"
    listed_items ||--o{ rentals : "rented in (item_id)"

    users {
        INTEGER id PK "AUTOINCREMENT"
        TEXT username UK "NOT NULL, UNIQUE, CHECK length(trim(username)) > 0, stored trimmed and lowercased"
        TEXT password "NOT NULL, bcrypt hash such as $2b$12$...,"
        TEXT created_at "NOT NULL, DEFAULT now as yyyy-MM-dd HH:mm"
    }

    listed_items {
        INTEGER item_id PK "AUTOINCREMENT"
        INTEGER owner_id FK "NOT NULL, references users.id, the user who listed it"
        TEXT item_name "NOT NULL, CHECK length(trim(item_name)) > 0"
        TEXT description "NOT NULL, may be empty"
        INTEGER cost_per_day "NOT NULL, CHECK cost_per_day > 0"
        TEXT status "NOT NULL, DEFAULT available, CHECK IN (available, rented, unlisted)"
        TEXT created_at "NOT NULL, DEFAULT now as yyyy-MM-dd HH:mm"
    }

    rentals {
        INTEGER rental_id PK "AUTOINCREMENT"
        INTEGER item_id FK "NOT NULL, references listed_items.item_id, only one active per item"
        INTEGER renter_id FK "NOT NULL, references users.id, never the item's owner"
        TEXT start_time "NOT NULL, yyyy-MM-dd HH:mm"
        TEXT end_time "NOT NULL, CHECK end_time > start_time"
        TEXT returned_at "NULL while active, NOT NULL once closed"
        TEXT status "NOT NULL, DEFAULT active, CHECK IN (active, closed)"
    }
```

## Relationships

| From | To | Cardinality | Meaning |
|---|---|---|---|
| `users.id` | `listed_items.owner_id` | one to many | A user owns zero or more items. Every item has exactly one owner. |
| `users.id` | `rentals.renter_id` | one to many | A user rents zero or more times. Every rental has exactly one renter. |
| `listed_items.item_id` | `rentals.item_id` | one to many | An item has zero or more rentals over time. Rentals are never deleted, so this is its history. |

`users` is referenced twice: as the owner of items and as the renter in rentals. Every registered user can be both. They own the items they list, and they are the renter on the rentals they start by browsing other users' listings. Both ids come from the logged-in session, never from typed input.

## Constraints that span columns or tables

| Table | Rule | Enforced by |
|---|---|---|
| `rentals` | `status = 'active'` requires `returned_at IS NULL`, and `status = 'closed'` requires `returned_at IS NOT NULL` | table-level `CHECK` |
| `rentals` | at most one `active` rental per item | partial unique index `index_one_active_rental_per_item` on `rentals(item_id) WHERE status = 'active'` |
| `rentals` | an item marked `rented` has exactly one active rental | service layer, in one transaction, because a `CHECK` cannot read another table |
| `rentals` | `renter_id` is never the item's `owner_id`: you can't rent your own item | service layer (`RentalService.rent`), because a `CHECK` cannot read another table |
| `listed_items` | only the owner (`owner_id` = the logged-in user) may delist, relist, or confirm a return on an item | service layer (`Ownership.requireOwner`), checked against the item loaded from the database |
| `listed_items` | allowed status moves (available to rented or unlisted, rented to available or unlisted, unlisted to available) | `ItemStatus` state machine in code |
| `users` | `password` holds a bcrypt hash, never the plaintext. Usernames are 3-50 characters of `a-z`, `0-9` and `_` | service layer (`AuthService` with `BcryptPasswordHasher`, `UserValidator`) |
| all | foreign keys are enforced | `PRAGMA foreign_keys = ON` on every connection |

There are no `ON DELETE` actions, because nothing is ever deleted. Items are removed softly through the `unlisted` status.
