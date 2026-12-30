// JDK 25 only (JEP 513 flexible constructor bodies, JEP 511 module import declarations).
// Run: java jdk25/InsufficientFunds.java
import module java.base;

public class InsufficientFunds extends IllegalStateException {

    public InsufficientFunds(String accountNumber, BigDecimal requested) {
        // Before JDK 25 nothing could come before super(...). Now the arguments can be checked first,
        // as long as this code does not use the object being constructed.
        Objects.requireNonNull(requested, "requested");
        if (accountNumber == null || accountNumber.isBlank()) {
            throw new IllegalArgumentException("Account number is required");
        }
        super("Insufficient funds in account " + accountNumber + " for " + requested.toPlainString());
    }

    public static void main(String[] args) {
        System.out.println(new InsufficientFunds("FF00ASHA0001", new BigDecimal("250.00")).getMessage());
        try {
            new InsufficientFunds(" ", BigDecimal.ONE);
        } catch (IllegalArgumentException refused) {
            System.out.println("Refused before super(): " + refused.getMessage());
        }
        List<String> imported = List.of("java.util.List", "java.math.BigDecimal", "java.util.Objects");
        System.out.println("From one module import: " + imported);
    }
}
