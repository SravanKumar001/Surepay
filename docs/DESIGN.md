# SurePay design system

## 1. Direction
A well-kept private ledger: warm paper, olive ink, ruled lines, exact numbers. Calm, dense where work happens, generous where a decision happens. Hierarchy comes from type, space and hairline rules, not from boxes and effects.

**Never:** gradients, glassmorphism or blur, glows, grids of identical stat cards, oversized rounded corners, pill-shaped everything, emoji, decorative blobs or illustrations, centred marketing heroes inside the app, purple or blue default accents, icon in a tinted circle, filler copy.

**Test for every screen:** if a box, border, icon or colour can be removed without losing meaning, remove it.

## 2. Colour
### Brand palette
| Token | Hex | Use |
|---|---|---|
| `--olive-deep` | #414B32 | Primary actions, active navigation, headings, links |
| `--olive-muted` | #858E70 | Input borders on white or linen, chart secondary series, large decorative type |
| `--sage` | #DADFD0 | Hairline rules, selected and hover rows, quiet fills |
| `--linen` | #F4F1E8 | Page background |
| `--white` | #FFFFFF | Work surfaces: tables, forms, checkout panel |

### Derived colours (additions to the brand palette)
| Token | Hex | Use |
|---|---|---|
| `--ink` | #1F2418 | Body text and figures |
| `--ink-soft` | #5A624A | Secondary text, labels, captions |
| `--olive-press` | #2F3724 | Primary hover and pressed |
| `--success` | #3D6636 | Succeeded |
| `--warning` | #7A5200 | Processing, flagged, review |
| `--danger` | #93392B | Failed, blocked, destructive |

### Measured contrast (WCAG)
| Foreground | White | Linen | Sage |
|---|---|---|---|
| `--ink` | 15.86 | 14.05 | 11.67 |
| `--olive-deep` | 9.22 | 8.17 | 6.78 |
| `--ink-soft` | 6.40 | 5.67 | 4.71 |
| `--success` | 6.66 | 5.90 | 4.90 |
| `--warning` | 6.92 | 6.13 | 5.09 |
| `--danger` | 7.34 | 6.50 | 5.40 |
| `--olive-muted` | 3.44 | 3.05 | 2.53 |

White on `--olive-deep` is 9.22, on `--olive-press` 12.41, on `--danger` 7.34.

**Rule:** `--olive-muted` is never used for body or label text, and never as a control boundary on sage. Colour never carries meaning alone.

Light theme only in v1.

## 3. Typography
| Family | Role |
|---|---|
| Instrument Serif (400 only) | Page titles, checkout merchant and title, auth headings. Never below 24 px, never synthetic bold. |
| Geist (400, 500, 600) | Interface, body, controls, tables, all money amounts |
| IBM Plex Mono (400, 500) | IDs, API keys, code, signatures, webhook payloads |

| Style | Size / line | Family, weight |
|---|---|---|
| display | 48 / 52 | Instrument Serif |
| title | 32 / 38 | Instrument Serif |
| figure | 28 / 34 | Geist 500, tabular |
| heading | 18 / 26 | Geist 600 |
| body | 15 / 23 | Geist 400 |
| ui | 14 / 20 | Geist 400 or 500 |
| label | 13 / 18 | Geist 500, `--ink-soft` |
| mono | 13 / 20 | IBM Plex Mono |

- Sentence case everywhere. No all-caps tracking labels.
- Amounts and table numbers use `font-variant-numeric: tabular-nums`, right-aligned.
- Money: `₹1,49,900.00` (en-IN grouping, always two decimals). Verify the ₹ glyph renders in Geist and not a fallback.
- Dates: `27 Nov 2026, 15:00` in Asia/Kolkata.
- Measure for prose: at most 68 characters.

## 4. Space, shape, motion
- **Spacing (px):** 4, 8, 12, 16, 24, 32, 48, 64, 96.
- **Radius:** 4 px controls, 6 px dialogs and checkout panel, 0 tables and page regions.
- **Rules:** 1 px `--sage`. A 1 px `--olive-deep` rule marks totals and table headers, as in accounting.
- **Elevation:** none, except dialogs and menus: `0 8px 24px rgb(31 36 24 / 0.12)`.
- **Motion:** 120–180 ms ease-out for state changes only. No entrance animations on page load. Honour `prefers-reduced-motion`.
- **Icons:** few, 16 px, 1.5 px stroke, inline SVG, always with a text label or accessible name.

All values are CSS custom properties; components never hardcode colours or sizes outside these scales.

## 5. Layout
### Dashboard
- Left navigation 232 px on linen, separated by one rule. Wordmark "SurePay" in Instrument Serif. Active item: `--olive-deep` text with a 2 px left rule.
- A persistent "Sandbox" marker sits by the merchant name.
- Content on white, max width 1200 px, 48 px side padding.
- Page header: serif title on the left, one primary action on the right, then a rule.
- Below 900 px the navigation becomes a menu drawer; side padding 16 px.

### Overview
A statement, not a card grid: a row of key figures divided by vertical rules (label above, figure below), a date-range control, one full-width chart, then recent payments. On narrow screens figures stack as ruled rows.

### Transaction detail
Two columns: left is the timeline, refunds, events and ledger entries; right is a definition list of facts. Single column below 900 px.

### Hosted checkout
- Split view: linen side with merchant, description and amount (serif title, large figure); white side with the form. Stacks below 760 px with the amount first.
- Method choice is a two-option segmented control (Card, UPI); the selected option has an olive fill and white text.
- One primary button naming the amount: "Pay ₹1,499.00".
- "Sandbox: no real money moves" is always visible, with a disclosure listing the test instruments from `docs/PRODUCT.md`.
- UPI waiting state explains what is happening and updates by itself.
- No dashboard navigation or third-party requests.

### Auth
A single narrow column on linen, serif heading, left-aligned fields. No side art.

## 6. Components
| Component | Rules |
|---|---|
| Button | Primary: olive fill, white text. Secondary: 1 px olive-muted border. Quiet: text only. Destructive: danger fill, only in confirmations. Height 36 px (44 px on checkout and touch). Busy state keeps width and says what it is doing. |
| Input, select | Label above, 36 px (44 px on touch), white, 1 px olive-muted border. Errors below the field with text, `aria-describedby`. Placeholder is never the label. |
| Table | The main surface. Header in label style with an olive rule; rows 44 px, sage rules, hover sage at 40%. Entire row opens detail, with a real link for keyboard users. Below 700 px, rows become stacked entries. |
| Status | A 6 px mark plus a word in the status colour. No filled pills. Succeeded (success), Processing (warning), Failed/Blocked (danger), Canceled/Expired/Incomplete (ink-soft), Refunded/Partially refunded (olive-deep). |
| Filters | One row above the table; active filters shown as removable text chips; state kept in the URL. |
| Dialog | For confirmations and short forms. Focus trapped and returned. Refunds restate amount and payment. |
| Secret reveal | Mono field, copy button, plain warning that it won't be shown again. |
| Ledger entries | Account, debit column, credit column, ruled total showing they balance. |
| Toast | Confirms completed actions only, bottom right, polite live region. Errors that need action stay inline. |
| Pagination | "Newer" and "Older" for cursor lists. |

## 7. Data states
Every data view handles all of:
- **Loading:** static skeleton rules matching the layout; no spinner pages.
- **Empty:** one sentence saying what will appear and the action that creates it.
- **Error:** what failed, a retry, and the request ID.
- **Filtered empty:** say filters exclude everything; offer to clear them.

Never show sample or placeholder numbers.

## 8. Charts
Hand-built SVG. Gross volume in `--olive-deep`, refunds in `--olive-muted` with a different pattern or direct label. Sage gridlines, labelled axes, no 3D, area gradients or smoothing. Values on hover and keyboard focus, and an equivalent data table.

## 9. Voice
Plain, specific, brief. "Refund ₹500.00", not "Submit". "Card declined: insufficient funds. Try another test card.", not "Oops! Something went wrong". No exclamation marks.

## 10. Accessibility
WCAG 2.2 AA. Full keyboard use; visible focus (2 px `--olive-deep` outline, 2 px offset); semantic HTML first; 24 px minimum targets (44 px on checkout); labelled landmarks and tables; status changes announced.
