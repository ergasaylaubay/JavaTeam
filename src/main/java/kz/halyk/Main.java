package kz.halyk;

import java.math.BigDecimal;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import kz.halyk.common.Money;
import kz.halyk.db.Database;
import kz.halyk.member1.*;
import kz.halyk.member2.TransferService;
import kz.halyk.member3.LoanCalculator;
import kz.halyk.member4.*;
import kz.halyk.model.*;
import kz.halyk.model.Currency;

public final class Main {
  private final Scanner input = new Scanner(System.in, java.nio.charset.StandardCharsets.UTF_8);
  private final ClientService clients;
  private final ExchangeService exchange = new ExchangeService();
  private final FraudService fraud = new FraudService(exchange);
  private final TransferService transfers;
  private final LoanCalculator loans = new LoanCalculator();
  private final ReportService reports = new ReportService();

  private Main(Path file) throws Exception {
    Database db = new Database(file);
    clients = new ClientService(db);
    transfers = new TransferService(db, exchange, fraud, Clock.systemUTC());
    System.out.println("База: " + file.toAbsolutePath());
  }

  public static void main(String[] args) throws Exception {
    Path file = Path.of(System.getProperty("bank.db", "data/halyk-mvp.db"));
    new Main(file).run();
  }

  private void run() {
    System.out.println("HALYK MVP — оқу жүйесі. Нақты банкке қосылмайды.");
    System.out.println(
        "Алғаш рет: 1 — демо деректер. Қауіпсіздік растауы — консольдегі симуляция.");
    while (true) {
      System.out.println(
          """

1. Демо деректер қосу (тек бос базаға)
2. Клиенттер мен шоттар
3. Клиент тіркеу
4. Шот ашу
5. Аударым жасау
6. Күтіп тұрған аударымдар: растау / бас тарту
7. Валюта айырбастау
8. Несие калькуляторы + CSV
9. Операциялар журналы
10. Аналитика, фрод есебі және CSV
11. Аударымдар пакеті (4 ағын)
12. Шотты бұғаттау / ашу
13. Клиентті іздеу
0. Шығу
""");
      if (!input.hasNextLine()) return;
      try {
        String choice = text("Таңдау");
        switch (choice) {
          case "0" -> {
            return;
          }
          case "1" ->
              System.out.println(
                  clients.seedDemo()
                      ? "Демо деректер қосылды"
                      : "База бос емес: өзгеріс жасалмады");
          case "2" -> {
            clients.clients().forEach(System.out::println);
            clients.accounts().forEach(System.out::println);
          }
          case "3" -> System.out.println(clients.register(text("Аты-жөні")));
          case "4" ->
              System.out.println(
                  clients.openAccount(
                      number("Клиент ID"),
                      AccountType.valueOf(text("CARD / DEPOSIT / LOAN").toUpperCase(Locale.ROOT)),
                      Currency.valueOf(text("KZT / USD / EUR").toUpperCase(Locale.ROOT))));
          case "5" -> transfer();
          case "6" -> confirm();
          case "7" -> exchange();
          case "8" -> loan();
          case "9" -> history();
          case "10" -> report();
          case "11" -> batch();
          case "12" -> {
            clients.status(
                number("Шот ID"),
                AccountStatus.valueOf(text("ACTIVE / BLOCKED").toUpperCase(Locale.ROOT)));
            System.out.println("Күйі жаңартылды");
          }
          case "13" -> {
            long id = number("Клиент ID");
            System.out.println(clients.findClient(id));
            clients.accounts().stream()
                .filter(a -> a.clientId() == id)
                .forEach(System.out::println);
          }
          default -> System.out.println("Мәзір нөмірі қате");
        }
      } catch (NoSuchElementException ex) {
        return;
      } catch (Exception ex) {
        System.out.println("Қате: " + ex.getMessage());
      }
    }
  }

  private String text(String prompt) {
    System.out.print(prompt + ": ");
    return input.nextLine().trim();
  }

  private long number(String prompt) {
    return Long.parseLong(text(prompt));
  }

  private BigDecimal money(String prompt) {
    return new BigDecimal(text(prompt).replace(',', '.'));
  }

  private String operationId() {
    String id = text("Operation ID (бос қалдырсаңыз автоматты)");
    return id.isBlank() ? UUID.randomUUID().toString() : id;
  }

  private void transfer() throws Exception {
    String id = operationId();
    long from = number("Жіберуші шот ID"), to = number("Алушы шот ID");
    show(transfers.transfer(id, from, to, money("Сома")));
  }

  private void show(TransferRequest r) {
    System.out.println("ID=" + r.id() + " | " + r.status() + " | " + r.reason());
    if (r.status().equals("PENDING_CONFIRMATION"))
      System.out.println("Ақша алынбады. Растау үшін 6 мәзірі. Мерзімі UTC: " + r.expiresAt());
  }

  private void confirm() throws Exception {
    List<TransferRequest> pending =
        transfers.requests().stream()
            .filter(r -> r.status().equals("PENDING_CONFIRMATION"))
            .toList();
    if (pending.isEmpty()) {
      System.out.println("Күтіп тұрған аударым жоқ");
      return;
    }
    pending.forEach(this::show);
    String id = text("Сұрау ID (бос — қайту)");
    if (id.isBlank()) return;
    String answer = text("ДЕМО: APPROVE — растау; REJECT — бас тарту");
    if (!answer.equalsIgnoreCase("APPROVE") && !answer.equalsIgnoreCase("REJECT"))
      throw new IllegalArgumentException("APPROVE немесе REJECT енгізіңіз");
    show(transfers.decide(id, answer.equalsIgnoreCase("APPROVE")));
  }

  private void exchange() throws Exception {
    String id = operationId();
    long from = number("Бастапқы шот ID"), to = number("Мақсатты шот ID");
    BigDecimal amount = money("Сома");
    Account a = clients.account(from), b = clients.account(to);
    long quoted = exchange.quote(Money.minor(amount), a.currency(), b.currency());
    System.out.println("Оқу бағамы бойынша: " + Money.amount(quoted) + " " + b.currency());
    if (text("Орындау үшін YES").equalsIgnoreCase("YES"))
      show(transfers.exchange(id, from, to, amount));
  }

  private void loan() throws Exception {
    LoanCalculator.Schedule schedule =
        loans.calculate(
            money("Несие сомасы (KZT)"), money("Жылдық пайыз"), Math.toIntExact(number("Ай саны")));
    System.out.println("Жоспарлы айлық төлем: " + schedule.monthlyPayment());
    System.out.println("Ай | Төлем | Пайыз | Негізгі қарыз | Қалдық");
    schedule
        .rows()
        .forEach(
            r ->
                System.out.printf(
                    "%d | %s | %s | %s | %s%n",
                    r.month(), r.payment(), r.interest(), r.principal(), r.remainingDebt()));
    System.out.println(
        "Жалпы төлем: " + schedule.totalPayment() + "; жалпы пайыз: " + schedule.totalInterest());
    reports.loanCsv(Path.of("exports/loan.csv"), schedule);
    System.out.println("Сақталды: exports/loan.csv");
  }

  private void history() throws Exception {
    String id = text("Клиент ID (бос — барлық журнал)");
    List<Operation> rows =
        id.isBlank()
            ? transfers.history()
            : transfers.history(
                Long.parseLong(id),
                Instant.parse(text("Басталу UTC, мысалы 2026-01-01T00:00:00Z")),
                Instant.parse(text("Аяқталу UTC, мысалы 2027-01-01T00:00:00Z")));
    if (rows.isEmpty()) System.out.println("Операция жоқ");
    else rows.forEach(System.out::println);
  }

  private void report() throws Exception {
    List<Operation> snapshot = transfers.history();
    var summary = reports.summary(snapshot);
    var alerts = fraud.frequencyAlerts(snapshot);
    System.out.println("Аударым жиынтығы:");
    summary.forEach(System.out::println);
    System.out.println("Жиілік бойынша белгілер: " + alerts.size());
    alerts.forEach(System.out::println);
    var requests = transfers.requests();
    System.out.println("Тексеру және сәтсіз сұраулар:");
    requests.stream().filter(r -> !r.reason().isEmpty()).forEach(this::show);
    reports.summaryCsv(Path.of("exports/summary.csv"), summary);
    reports.fraudCsv(Path.of("exports/fraud.csv"), alerts);
    reports.requestsCsv(Path.of("exports/requests.csv"), requests);
    System.out.println("Сақталды: exports/summary.csv, fraud.csv, requests.csv");
  }

  private void batch() throws Exception {
    long from = number("Жіберуші шот ID"), to = number("Алушы шот ID");
    BigDecimal amount = money("Бір аударым сомасы");
    long count = number("Аударым саны (1–100)");
    if (count < 1 || count > 100) throw new IllegalArgumentException("Саны 1–100 болуы керек");
    List<TransferService.BatchItem> items = new ArrayList<>();
    for (int i = 0; i < count; i++)
      items.add(new TransferService.BatchItem(UUID.randomUUID().toString(), from, to, amount));
    transfers.batch(items).forEach(System.out::println);
  }
}
