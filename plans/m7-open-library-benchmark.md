# M7 Open Library lookup benchmark

On 2 December 2026, the development workstation sent six public searches to Open Library using the Android client's fields, a 12-edition limit, an identifying User-Agent and at least one second between requests. Elapsed time measures the first complete JSON response on this connection. The requests used public examples only. This is a small functional and latency sample.

| Search | Seconds | First edition | Result |
| --- | ---: | --- | --- |
| 9780439554930 | 2.45 | OL26018592M | Scholastic 2003 edition, exact ISBN, one edition |
| 9780618640157 | 3.24 | OL3404981M | 2005 *The Lord of the Rings*, exact ISBN, one edition |
| 9780441172719 | 2.31 | OL26790943M | *Dune*, exact ISBN, five matching editions under one work |
| Kindred / Octavia Butler | 2.01 | OL50718274M | 2024 *Kindred*, ISBN 9780807008096 |
| Beloved / Toni Morrison | 1.74 | OL44259476M | 2014 *Beloved*, ISBN 9781411474116 |
| Things Fall Apart / Chinua Achebe | 1.52 | OL37078252M | 2002 *Things Fall Apart*, ISBN 9780078283987 |

All three ISBN queries returned the requested identifier in the first edition. Two of three searches uniquely identified an edition eligible for automatic matching when local metadata agreed. All three title searches returned the expected work and author. Those queries cannot establish which printing the reader owns. The catalog included additional contributor names on *Kindred*. Title/author searches and ambiguous ISBNs therefore require review.

The combined search for the first two ISBNs returned both works in 1.36 seconds. Deft requests the first book separately for earlier feedback, then groups up to eight ISBNs and caches successful responses for seven days. When Open Library truncates a combined result, Deft checks each ISBN individually. The edition endpoint exposes all five *Dune* candidates for review. A 12-result limit bounds the preview and the reported total prevents a truncated result from qualifying as unique. Throughput will vary by connection and query. Large library harvesting is outside the provider's intended use.

[Open Library edition-search implementation](https://github.com/internetarchive/openlibrary/blob/master/openlibrary/fastapi/search.py) · [Open Library usage guidelines](https://openlibrary.org/developers/api)
