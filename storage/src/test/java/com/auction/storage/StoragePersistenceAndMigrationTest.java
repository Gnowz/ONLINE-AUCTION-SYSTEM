package com.auction.storage;

import com.auction.common.enums.AuctionStatus;
import com.auction.common.enums.BidType;
import com.auction.common.model.Auction;
import com.auction.common.model.AutoBidConfig;
import com.auction.common.model.Bid;
import com.auction.common.model.Bidder;
import com.auction.common.model.Electronics;
import com.auction.common.model.Seller;
import com.auction.storage.integrity.DataIntegrityChecker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StoragePersistenceAndMigrationTest {

    @TempDir
    Path tempDir;

    @Test
    void persistsAllEntitiesSafelyKeepsAutoBidPrivateAndRecoversFromCorruptedFileViaBackup() throws Exception {
        Path dataDir = tempDir.resolve("authoritative-data");
        StorageContext ctx = new StorageContext(dataDir);

        Seller seller = new Seller("seller1", "hash1", "s@example.com", "Hanoi Fine Tech");
        Bidder bidder = new Bidder("bidder1", "hash2", "b@example.com");
        ctx.users().save(seller);
        ctx.users().save(bidder);

        Electronics item = new Electronics(seller.getId(), "Camera", "Mirrorless camera",
                new BigDecimal("15000000"), "Sony", 24);
        item.setImageData("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        ctx.items().save(item);

        Instant start = Instant.parse("2026-12-18T10:00:00Z");
        Instant extendedEnd = Instant.parse("2026-12-18T12:04:00Z");
        Auction auction = new Auction(item.getId(), seller.getId(), item.getStartingPrice(),
                new BigDecimal("500000"), start, start.plusSeconds(7200));
        auction.setStatus(AuctionStatus.RUNNING);
        auction.setCurrentPrice(new BigDecimal("15500000"));
        auction.setLeadingBidderId(bidder.getId());
        auction.setEndTime(extendedEnd);
        auction.setExtensionCount(2);
        ctx.auctions().save(auction);
        // Trigger second save so .bak backup snapshot is written on disk
        ctx.auctions().save(auction);

        Bid bid1 = new Bid(auction.getId(), bidder.getId(), new BigDecimal("15000000"), start.plusSeconds(10), BidType.AUTO);
        Bid bid2 = new Bid(auction.getId(), bidder.getId(), new BigDecimal("15500000"), start.plusSeconds(20), BidType.AUTO);
        ctx.bids().save(bid1);
        ctx.bids().save(bid2);

        String secretCeiling = "98765432100";
        AutoBidConfig autoBid = new AutoBidConfig(auction.getId(), bidder.getId(),
                new BigDecimal(secretCeiling), ctx.autoBids().nextRegistrationOrder(), start.plusSeconds(5));
        ctx.autoBids().save(autoBid);

        // Verify public auctions.dat and bids.dat NEVER contain private ceiling digits
        String auctionsRaw = Files.readString(dataDir.resolve("auctions.dat"), StandardCharsets.ISO_8859_1);
        String bidsRaw = Files.readString(dataDir.resolve("bids.dat"), StandardCharsets.ISO_8859_1);
        assertFalse(auctionsRaw.contains(secretCeiling), "Public auctions.dat must never store private max limits.");
        assertFalse(bidsRaw.contains(secretCeiling), "Public bids.dat must never store private max limits.");

        // Simulate partial-write / crash corruption on primary auctions.dat and verify .bak recovery
        Files.writeString(dataDir.resolve("auctions.dat"), "CORRUPTED_PARTIAL_BYTES");

        StorageContext reloaded = new StorageContext(dataDir);
        assertEquals(2, reloaded.users().findAll().size());
        assertEquals(1, reloaded.items().findAll().size());

        Auction recoveredAuction = reloaded.auctions().findById(auction.getId()).orElseThrow();
        assertEquals(extendedEnd, recoveredAuction.getEndTime());
        assertEquals(2, recoveredAuction.getExtensionCount());
        assertEquals(0, new BigDecimal("15500000").compareTo(recoveredAuction.getCurrentPrice()));

        List<Bid> loadedBids = reloaded.bids().findByAuctionId(auction.getId());
        assertEquals(2, loadedBids.size());
        assertEquals(BidType.AUTO, loadedBids.get(0).getBidType());

        AutoBidConfig loadedAuto = reloaded.autoBids().findByAuctionAndBidder(auction.getId(), bidder.getId()).orElseThrow();
        assertEquals(0, new BigDecimal(secretCeiling).compareTo(loadedAuto.getMaxAmount()));

        DataIntegrityChecker checker = new DataIntegrityChecker(
                reloaded.auctions(), reloaded.bids(), reloaded.autoBids());
        assertTrue(checker.check().isEmpty());
    }

    @Test
    void dataDirectoryManagerMigratesLegacyDataBacksUpAndNeverOverwritesNewerTargetFiles() throws Exception {
        Path legacyDir = tempDir.resolve("legacy-data");
        Path targetDir = tempDir.resolve("LocalAppData").resolve("OnlineAuctionSystem").resolve("data");
        Files.createDirectories(legacyDir);
        Files.createDirectories(targetDir);

        Path legacyUsers = legacyDir.resolve("users.dat");
        Path legacyAuctions = legacyDir.resolve("auctions.dat");
        Files.writeString(legacyUsers, "legacy-users-payload");
        Files.writeString(legacyAuctions, "legacy-older-auctions");
        Files.setLastModifiedTime(legacyAuctions, FileTime.from(Instant.parse("2026-12-01T00:00:00Z")));

        // Target already has a NEWER auctions.dat that must NOT be overwritten
        Path newerTargetAuctions = targetDir.resolve("auctions.dat");
        Files.writeString(newerTargetAuctions, "target-newer-auctions");
        Files.setLastModifiedTime(newerTargetAuctions, FileTime.from(Instant.parse("2026-12-18T00:00:00Z")));

        DataDirectoryManager.MigrationReport report =
                DataDirectoryManager.migrateLegacyDirectory(legacyDir, targetDir);

        assertNotNull(report.backupDir());
        assertTrue(Files.exists(report.backupDir().resolve("migration-manifest.properties")));
        assertTrue(Files.exists(report.backupDir().resolve("legacy-source").resolve("users.dat")));
        assertTrue(report.migratedFiles().contains("users.dat"));
        assertTrue(report.skippedNewerTargetFiles().contains("auctions.dat"));

        assertEquals("legacy-users-payload", Files.readString(targetDir.resolve("users.dat")));
        assertEquals("target-newer-auctions", Files.readString(targetDir.resolve("auctions.dat")));
    }
}
