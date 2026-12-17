package com.auction.common.model;

import com.auction.common.enums.ItemType;

import java.math.BigDecimal;

public class Vehicle extends Item {
    private static final long serialVersionUID = 1L;

    private String brand;
    private int manufactureYear;
    private int mileageKm;

    public Vehicle(String sellerId, String name, String description, BigDecimal startingPrice,
                   String brand, int manufactureYear, int mileageKm) {
        super(sellerId, name, description, startingPrice, ItemType.VEHICLE);
        this.brand = brand;
        this.manufactureYear = manufactureYear;
        this.mileageKm = mileageKm;
    }

    @Override
    public String describe() {
        return "Phương tiện: " + getName() + " - Hãng " + brand + ", đời " + manufactureYear
                + ", đã đi " + mileageKm + " km";
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = brand;
    }

    public int getManufactureYear() {
        return manufactureYear;
    }

    public void setManufactureYear(int manufactureYear) {
        this.manufactureYear = manufactureYear;
    }

    public int getMileageKm() {
        return mileageKm;
    }

    public void setMileageKm(int mileageKm) {
        this.mileageKm = mileageKm;
    }
}