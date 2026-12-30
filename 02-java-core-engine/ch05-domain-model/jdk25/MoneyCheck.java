// JDK 25 only (JEP 512): a compact source file. No class declaration, an instance main method, and
// the java.base module imported automatically, so BigDecimal needs no import.
// Run: java jdk25/MoneyCheck.java
void main() {
    IO.println("double:     " + (0.1 + 0.2));
    IO.println("BigDecimal: " + new BigDecimal("0.1").add(new BigDecimal("0.2")));
}
