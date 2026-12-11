/*
 * Copyright (c) 2010-2026 Contributors to the openHAB project
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.openhab.binding.enever.internal;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.binding.enever.internal.payloads.EneVerPrice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@NonNullByDefault
public class EPrices {

    public static final String SOLAR_CONTROL = "solar";
    public static final String PRICES_CONTROL = "prices";

    private Map<LocalDate, Double> averagePrices = new Hashtable<>();
    private Map<LocalDate, EneVerPrice> maxPrices = new Hashtable<>();

    private final Logger logger = LoggerFactory.getLogger(EPrices.class);

    private TreeSet<EneVerPrice> allPrices = new TreeSet<EneVerPrice>();
    private Double treshold = 0.15;

    public EPrices(Double minMaxTreshold, Double priceTreshold) {
        this.treshold = priceTreshold;
    }

    public void addPrices(List<EneVerPrice> prices) {
        allPrices.addAll(prices);
        allPrices.stream().sorted();

        allPrices.stream()
                .collect(
                        Collectors.groupingBy(EneVerPrice::getDatum, Collectors.averagingDouble(EneVerPrice::getPrijs)))
                .forEach((date, avg) -> {
                    if (!averagePrices.containsKey(date)) {
                        averagePrices.put(date, avg);
                    }
                });

        allPrices.stream().collect(Collectors.groupingBy(EneVerPrice::getDatum,
                Collectors.maxBy((p1, p2) -> p1.getPrijs().compareTo(p2.getPrijs())))).forEach((date, max) -> {
                    maxPrices.put(date, max.get());
                });
        allPrices.removeIf(ep -> ep.getDatumTijd().isBefore(ZonedDateTime.now().minusHours(1)));
    }

    public TreeSet<EneVerPrice> getAllPrices() {
        return allPrices;
    }

    public boolean containsDate(LocalDate date) {
        return allPrices.stream().anyMatch(ep -> ep.getDatum().equals(date));
    }

    public EneVerPrice getMaxPriceFor(LocalDate date) {
        var mp = maxPrices.get(date);
        if (mp == null) {
            mp = new EneVerPrice();
        }
        return mp;
    }

    public EneVerPrice getAveragePriceFor(LocalDate date) {
        var ap = averagePrices.get(date);
        if (ap == null) {
            return new EneVerPrice();
        }
        return new EneVerPrice(date, ap);
    }

    public boolean hasPriceFor(ZonedDateTime datetime) {
        return getPriceFor(datetime).isValid();
    }

    public EneVerPrice getPriceFor(ZonedDateTime datetime) {
        // logger.debug("Getting price for {}", datetime);
        // logger.debug("All prices: {}", allPrices);
        // logger.debug("Average prices: {}", averagePrices);

        int minutes = 45;
        if (datetime.getMinute() < 15) {
            minutes = 0;
        } else if (datetime.getMinute() < 30) {
            minutes = 15;
        } else if (datetime.getMinute() < 45) {
            minutes = 30;
        }
        var dt = datetime.withMinute(minutes).withSecond(0).withNano(0);

        var price = allPrices.stream().filter(ep -> ep.getDatumTijd().isEqual(dt)).findFirst().orElse(null);
        // logger.debug("Price for {} is {}", dt, price);
        if (price != null) {
            var avgPrice = averagePrices.get(datetime.toLocalDate());

            if (avgPrice != null) {
                if (price.getPrijs() <= (avgPrice * (1 - treshold))) {
                    price.isGoedkoop = true;
                }
                if (price.getPrijs() > (avgPrice * (1 + treshold))) {
                    price.isDuur = true;
                }
            }
        } else {
            price = new EneVerPrice();
        }

        return price;
    }

    public EneVerPrice getHourlyPriceFor(ZonedDateTime datetime) {
        var start = datetime.withMinute(0).withSecond(0).withNano(0);
        var end = start.plusHours(1);

        var price = allPrices.stream()
                .filter(ep -> ep.getDatumTijd().isAfter(start.minusSeconds(1)) && ep.getDatumTijd().isBefore(end))
                .collect(Collectors.averagingDouble(EneVerPrice::getPrijs));

        return new EneVerPrice(start, price, 0.0);
    }
}
