package com.haligali.messenger.data;

import com.haligali.messenger.model.Product;
import com.haligali.messenger.model.Shop;
import java.util.ArrayList;
import java.util.List;

/** Built-in demo storefront(s) so the shop feature is usable without any backend. */
public final class ShopSampleData {

    public static final String DEMO_SHOP_JID = "shop@" + com.haligali.messenger.XmppDefaults.XMPP_DOMAIN;
    public static final String DEMO_SHOP_NAME = "HaliGali Маркет";

    public static List<Shop> demoShops() {
        List<Shop> shops = new ArrayList<>();
        shops.add(haliGaliMarket());
        return shops;
    }

    public static Shop haliGaliMarket() {
        Shop shop = new Shop(DEMO_SHOP_JID, DEMO_SHOP_NAME,
                "Товары прямо в мессенджере. Заказы шлются по XMPP с шифрованием.", "🛍️");
        shop.products.add(new Product("p1", "Сумка-мессенджер", "Водонепроницаемая, 12 л, для ноутбука до 15″.",
                "2 490 ₽", 249000, "RUB", "🎒", true));
        shop.products.add(new Product("p2", "Умная колонка", "Голосовой помощник, Wi-Fi, Bluetooth, 12 Вт.",
                "4 990 ₽", 499000, "RUB", "🔊", true));
        shop.products.add(new Product("p3", "Беспроводные наушники", "Шумоподавление, 30 ч автономной работы.",
                "5 990 ₽", 599000, "RUB", "🎧", true));
        shop.products.add(new Product("p4", "Чехол для телефона", "Прозрачный, ударопрочный, беспроводная зарядка.",
                "990 ₽", 99000, "RUB", "📱", true));
        shop.products.add(new Product("p5", "Пауэрбанк 10000 мА·ч", "Два USB, быстрая зарядка, Type-C.",
                "1 990 ₽", 199000, "RUB", "🔋", true));
        shop.products.add(new Product("p6", "Подарочная карта", "Электронный код на любую сумму.",
                "1 000 ₽", 100000, "RUB", "🎁", true));
        return shop;
    }

    public static Shop shopByJid(String jid) {
        for (Shop s : demoShops()) {
            if (s.jid.equalsIgnoreCase(jid)) return s;
        }
        // any contact that looks like a shop
        Shop s = new Shop(jid, jid, "Магазин в мессенджере", "🏬");
        return s;
    }
}
