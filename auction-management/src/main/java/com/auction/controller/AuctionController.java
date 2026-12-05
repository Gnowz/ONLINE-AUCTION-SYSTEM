package com.auction.controller;

import com.auction.dto.*;
import com.auction.model.AuctionStatus;
import com.auction.service.AuctionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/auctions")
public class AuctionController {

    private final AuctionService service;

    public AuctionController(AuctionService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AuctionResponse create(@Valid @RequestBody CreateAuctionRequest req) {
        return AuctionResponse.from(service.createAuction(req));
    }

    @GetMapping
    public List<AuctionResponse> list(@RequestParam(required = false) AuctionStatus status) {
        return service.list(status).stream().map(AuctionResponse::from).toList();
    }

    @GetMapping("/{id}")
    public AuctionResponse get(@PathVariable Long id) {
        return AuctionResponse.from(service.getAuction(id));
    }

    @PutMapping("/{id}")
    public AuctionResponse update(@PathVariable Long id, @Valid @RequestBody UpdateAuctionRequest req) {
        return AuctionResponse.from(service.updateAuction(id, req));
    }

    @PostMapping("/{id}/cancel")
    public AuctionResponse cancel(@PathVariable Long id) {
        return AuctionResponse.from(service.cancelAuction(id));
    }

    @PostMapping("/{id}/close")
    public AuctionResponse close(@PathVariable Long id) {
        return AuctionResponse.from(service.closeNow(id));
    }

    @GetMapping("/{id}/winner")
    public WinnerResponse winner(@PathVariable Long id) {
        return service.getWinner(id);
    }

    @PostMapping("/{id}/bids")
    @ResponseStatus(HttpStatus.CREATED)
    public AuctionResponse bid(@PathVariable Long id, @Valid @RequestBody PlaceBidRequest req) {
        service.placeBid(id, req);
        return AuctionResponse.from(service.getAuction(id));
    }
}
