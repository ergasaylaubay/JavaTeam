package kz.halyk;

import static org.junit.jupiter.api.Assertions.*;

import kz.halyk.db.Database;
import kz.halyk.member1.ClientService;
import kz.halyk.model.*;
import org.junit.jupiter.api.Test;

class Member1Test extends BankTestBase {
  @Test
  void clientAndAllAccountTypes() throws Exception {
    Client c = clients.register("  Демо Ерқанат  ");
    assertEquals("Демо Ерқанат", c.fullName());
    for (AccountType type : AccountType.values()) {
      Account a = clients.openAccount(c.id(), type, Currency.KZT);
      assertEquals(type, a.type());
      assertEquals(0, a.balanceMinor());
      assertEquals(0, a.debtMinor());
      assertFalse(a.description().isBlank());
    }
  }

  @Test
  void invalidClientAndNameRejected() {
    assertThrows(IllegalArgumentException.class, () -> clients.register("  "));
    assertThrows(
        IllegalArgumentException.class,
        () -> clients.openAccount(999, AccountType.CARD, Currency.KZT));
  }

  @Test
  void exchangeQuotesInBothDirections() {
    assertEquals(10_000, exchange.quote(5_000_000, Currency.KZT, Currency.USD));
    assertEquals(5_000_000, exchange.quote(10_000, Currency.USD, Currency.KZT));
    assertThrows(
        IllegalArgumentException.class, () -> exchange.quote(1, Currency.KZT, Currency.USD));
  }

  @Test
  void persistenceAndSeedNeverRefills() throws Exception {
    balance(1, 12345);
    var reopened = new ClientService(new Database(dir.resolve("bank.db")));
    assertFalse(reopened.seedDemo());
    assertEquals(12345, reopened.account(1).balanceMinor());
    assertEquals(2, reopened.clients().size());
  }

  @Test
  void blockedAccountAndNonCardCannotMoveMoney() throws Exception {
    clients.status(1, AccountStatus.BLOCKED);
    assertEquals(
        "FAILED", transfers.transfer("blocked", 1, 2, new java.math.BigDecimal("100")).status());
    clients.status(1, AccountStatus.ACTIVE);
    assertEquals(
        "FAILED", transfers.transfer("deposit", 1, 4, new java.math.BigDecimal("100")).status());
    assertEquals(100_000_000, clients.account(1).balanceMinor());
  }
}
