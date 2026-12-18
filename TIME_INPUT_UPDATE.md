# Auction schedule time input update

The Create Auction dialog now uses a readable local date/time input instead of raw ISO-8601 UTC strings.

- Date: choose from the calendar; displayed as `dd/MM/yyyy`.
- Time: enter `HH:mm` using the 24-hour clock, for example `20:30`.
- Display timezone: `Asia/Ho_Chi_Minh` (UTC+7).
- The client converts the selected Vietnam local date/time to an `Instant` and continues sending the existing UTC ISO-8601 values (`startTime` and `endTime`) to the server. No server protocol or persistence format was changed.
- Default start remains one hour from now; default end remains 24 hours after the default start.

## Apply

Replace the existing file:

`client/src/main/java/com/auction/client/controller/SellerController.java`

with the updated file from this archive.

From the project root, build/install the client and its reactor dependencies, then launch JavaFX:

```powershell
mvn -pl client -am install
mvn -pl client org.openjfx:javafx-maven-plugin:0.0.8:run
```
