// JDK 24 or later (JEP 485, stream gatherers). After ./mvnw compile, run:
//   java -cp target/classes jdk25/RunningBalanceCheck.java
import com.digitechgenai.finflow.shared.money.Money;

import java.util.List;
import java.util.stream.Gatherers;

public class RunningBalanceCheck {

    public static void main(String[] args) {
        Money opening = Money.of("90.00", "USD");
        List<Money> changes = List.of(Money.of("0.10", "USD"), Money.of("-25.00", "USD"), Money.of("0.20", "USD"));

        // scan: like reduce, but emits every intermediate result, so the balance after each line.
        List<Money> balances = changes.stream()
                .gather(Gatherers.scan(() -> opening, Money::plus))
                .toList();

        balances.forEach(balance -> System.out.println(balance.toPlainString()));
    }
}
