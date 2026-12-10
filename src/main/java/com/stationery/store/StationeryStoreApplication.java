package com.stationery.store;

import org.salespointframework.EnableSalespoint;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@EnableSalespoint
public class StationeryStoreApplication {

    public static void main(String[] args) {
        SpringApplication.run(StationeryStoreApplication.class, args);
    }
}