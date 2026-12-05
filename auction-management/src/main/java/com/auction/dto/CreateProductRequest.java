package com.auction.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateProductRequest(@NotBlank String name, String description) {}
