package kz.halyk.member1;

import java.sql.*;
import java.util.*;
import kz.halyk.dao.*;
import kz.halyk.db.Database;
import kz.halyk.model.*;
import kz.halyk.model.Currency;

public final class ClientService {
  private final Database db;
  private final ClientDao clients = new ClientDao();
  private final AccountDao accounts = new AccountDao();

  public ClientService(Database db) {
    this.db = db;
  }

  public Client register(String name) throws SQLException {
    if (name == null || name.isBlank())
      throw new IllegalArgumentException("Аты-жөні бос болмауы керек");
    return db.transaction(c -> clients.create(c, name.trim()));
  }

  public Account openAccount(long client, AccountType type, Currency currency) throws SQLException {
    Objects.requireNonNull(type);
    Objects.requireNonNull(currency);
    return db.transaction(
        c -> {
          if (clients.find(c, client).isEmpty())
            throw new IllegalArgumentException("Клиент табылмады");
          return accounts.create(c, client, type, currency);
        });
  }

  public List<Client> clients() throws SQLException {
    try (Connection c = db.open()) {
      return clients.all(c);
    }
  }

  public List<Account> accounts() throws SQLException {
    try (Connection c = db.open()) {
      return accounts.all(c);
    }
  }

  public Client findClient(long id) throws SQLException {
    try (Connection c = db.open()) {
      return clients
          .find(c, id)
          .orElseThrow(() -> new IllegalArgumentException("Клиент табылмады"));
    }
  }

  public Account account(long id) throws SQLException {
    try (Connection c = db.open()) {
      return accounts.find(c, id).orElseThrow(() -> new IllegalArgumentException("Шот табылмады"));
    }
  }

  public void status(long id, AccountStatus status) throws SQLException {
    db.transaction(
        c -> {
          accounts.status(c, id, status);
          return null;
        });
  }

  // Демо ақшаны тек БОС базаға бір рет қосамыз. Қайта іске қосу балансты өзгертпейді.
  public boolean seedDemo() throws SQLException {
    return db.transaction(
        c -> {
          if (!clients.all(c).isEmpty()) return false;
          Client a = clients.create(c, "Демо Айдана"), b = clients.create(c, "Демо Бекзат");
          Account ak = accounts.create(c, a.id(), AccountType.CARD, Currency.KZT);
          accounts.create(c, b.id(), AccountType.CARD, Currency.KZT);
          Account au = accounts.create(c, a.id(), AccountType.CARD, Currency.USD);
          accounts.create(c, a.id(), AccountType.DEPOSIT, Currency.KZT);
          accounts.create(c, b.id(), AccountType.LOAN, Currency.KZT);
          accounts.balance(c, ak.id(), 100_000_000L); // 1 000 000 KZT
          accounts.balance(c, au.id(), 100_000L); // 1 000 USD
          return true;
        });
  }
}
