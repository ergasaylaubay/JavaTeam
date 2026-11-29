package kz.halyk.member1;

import java.math.*;
import java.util.Map;
import kz.halyk.common.Money;
import kz.halyk.model.Currency;

public final class ExchangeService {
  // Оқу бағамдары: нақты банктен немесе интернеттен алынбайды.
  private final Map<Currency, BigDecimal> kztRates =
      Map.of(
          Currency.KZT,
          BigDecimal.ONE,
          Currency.USD,
          new BigDecimal("500"),
          Currency.EUR,
          new BigDecimal("550"));

  public BigDecimal kztValue(long minor, Currency currency) {
    return Money.amount(minor).multiply(kztRates.get(currency));
  }

  public BigDecimal rate(Currency from, Currency to) {
    return kztRates.get(from).divide(kztRates.get(to), MathContext.DECIMAL128);
  }

  public long quote(long minor, Currency from, Currency to) {
    if (minor <= 0 || from == to)
      throw new IllegalArgumentException("Айырбастау сомасы/валютасы қате");
    return Money.minor(
        Money.amount(minor).multiply(rate(from, to)).setScale(2, RoundingMode.HALF_UP));
  }
}
