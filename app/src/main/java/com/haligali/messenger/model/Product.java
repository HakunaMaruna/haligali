package com.haligali.messenger.model;

/** A storefront product. */
public class Product {
    public String id;
    public String title;
    public String description;
    public String price;     // formatted, e.g. "1 290 ₽"
    public long priceMinor;  // price in kopecks/cents for totals
    public String currency;
    public String imageEmoji;
    public boolean inStock;

    public Product(String id, String title, String description, String price, long priceMinor,
                   String currency, String imageEmoji, boolean inStock) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.price = price;
        this.priceMinor = priceMinor;
        this.currency = currency;
        this.imageEmoji = imageEmoji;
        this.inStock = inStock;
    }
}
