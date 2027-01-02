# PocketIL transit generation, format 1

The Android and desktop helpers call `TransitPackBuilder.sealAndZip`. The output
is a ZIP with its components at the root. The builder hashes each component
while compressing it, appends the manifest, closes the ZIP, then replaces the
previous export. Never upload a real feed or the resulting ZIP to this repository.

## Manifest

`generation.manifest` uses ASCII, LF, a final newline and no blank lines.

```
PocketIL-Transit-Pack 1
timetable-schema 3
coverage YYYY-MM-DD YYYY-MM-DD
stops COUNT
```

One `file PATH BYTE_COUNT SHA256` line follows for each component, sorted
lexicographically by exact relative path. SHA-256 is lowercase hexadecimal
over the uncompressed bytes. The manifest excludes itself. Coverage includes
both endpoints, at most 99 days apart. The timetable uses Israel service
dates, respects calendar exceptions, and may include times after midnight.
Exceptional dates are excluded from the regular weekdays used for estimates.

- `timetable.sqlite`, `fares.pifr`, `geometry.bin`
- Under `foot/`, the required GraphHopper files are `nodes`, `edges`,
  `properties`, `location_index`, `geometry`, `edgekv_keys`, `edgekv_vals`,
  `nodes_ch_foot` and `shortcuts_foot`. The optional `turn_costs` file must
  appear in the manifest if included.

## Trust and replacement

PocketIL extracts only named components to private staging. It computes
a digest of the manifest locally and checks each component before activating
the generation. These hashes detect corruption. Anyone who can rewrite the
whole ZIP can also rewrite its manifest. There is no producer signature or
authenticated distribution catalog. Import only a package from a trusted source.

An atomic app-private record holds the current and previous digests. Importing
the same ZIP again preserves the prior generation. Rollback verifies that
generation again before switching. The user can explicitly remove older generations
while retaining the verified current and previous generations.

## Schedule update

The schedule ZIP has a zero-length `schedule-only` entry and the three root
components plus a full manifest. Its sorted `foot/` rows reference the exact
graph hashes and sizes from a prior full ZIP. It carries no graph files.
The reader requires an intact, matching installed graph, links its immutable
files into staging where possible, and verifies the complete generation before
activation. Export from PocketIL always includes the entire graph.
