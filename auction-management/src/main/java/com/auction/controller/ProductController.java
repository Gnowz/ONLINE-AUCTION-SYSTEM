package com.auction.controller;

import com.auction.dto.CreateProductRequest;
import com.auction.model.Product;
import com.auction.repository.ProductRepository;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Controller san pham toi thieu de co du lieu lien ket voi phien dau gia. */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductRepository repo;

    public ProductController(ProductRepository repo) { this.repo = repo; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Product create(@Valid @RequestBody CreateProductRequest req) {
        return repo.save(new Product(req.name(), req.description()));
    }

    @GetMapping
    public List<Product> list() { return repo.findAll(); }
}
