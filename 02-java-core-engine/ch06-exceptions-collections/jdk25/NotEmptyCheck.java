// JDK 25 only (JEP 513, flexible constructor bodies). After ./mvnw compile, run:
//   java -cp target/classes jdk25/NotEmptyCheck.java
import com.digitechgenai.finflow.shared.error.BusinessRuleViolationException;

import java.util.Objects;
import java.util.UUID;

public class NotEmptyCheck {

    /** AccountNotEmptyException as it could be written on JDK 25: the argument is checked before super(...). */
    static class AccountNotEmptyException extends BusinessRuleViolationException {

        AccountNotEmptyException(UUID accountId) {
            Objects.requireNonNull(accountId, "accountId");
            super("account-not-empty", "Account " + accountId + " still holds money and cannot be closed.");
        }
    }

    public static void main(String[] args) {
        var exception = new AccountNotEmptyException(UUID.fromString("a0000000-0000-0000-0000-000000000001"));
        System.out.println(exception.code() + ": " + exception.getMessage());
        try {
            new AccountNotEmptyException(null);
        } catch (NullPointerException refused) {
            System.out.println("Refused before super(): " + refused.getMessage());
        }
        // The JDK 21 version in src/main/java cannot check first; it would say "Account null still holds money".
        System.out.println(new com.digitechgenai.finflow.account.domain.AccountNotEmptyException(null).getMessage());
    }
}
