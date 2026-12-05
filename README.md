# Airline Management System (ALMS), Java Swing

Single airline teaching prototype built from the SRS in the SAD lab report.
Needs Java 17 or newer. No external libraries.

## Run
- Windows: double click `run.bat` (compiles, then opens the app)
- Linux or Mac: `sh run.sh`
- First launch creates and seeds `data/airline.dat`. Use `run.bat --reset` to wipe and reseed.
- Tests: `test.bat` runs 36 checks from report Appendix E and prints real PASS or FAIL lines.

## Demo accounts (also on the login screen, click a row to fill the form)
| Role | Username | Password |
|---|---|---|
| Administrator | admin | Admin@123 |
| Operations manager | ops | Ops@1234 |
| Reservation agent | agent | Agent@123 |
| Ground staff | ground1 | Ground@123 |
| Finance officer | finance | Finance@123 |
| Passenger | aarav, diya, kabir | Pass@1234 |

## Five minute demo (report Appendix B)
1. `ops`: Operations board, select AL 310, Crew roster (CAP-003 shows ineligible), Assign aircraft.
2. `diya`: Search DEL to BOM (default date), pick a seat, Hold seat, Proceed to payment.
   Card 4111 1111 1111 1111 approves, 4000 0000 0000 0002 declines. Save receipt PDF.
3. `ground1`: Check-in tab, retrieve K3M9TD, tick identity, Check in, boarding pass.
   Baggage tab: load H8R2WZ, track BAG0000002.
4. `finance`: Show overview, select a REFUND row, Quote refund.
5. Run `test.bat` and show the real results.

## Structure (report section 10.1)
alms/domain (rules, enums, entities), alms/service (role checked services), alms/repository (queries),
alms/infrastructure (transactions, payment simulator, PDF writer), alms/ui (Swing screens), alms/test.

## Storage note
The report proposes SQLite. A JDBC driver could not be downloaded in the build environment, so data is kept in a
transactional file store (data/airline.dat) behind repository classes. Any failure rolls the whole change back.
