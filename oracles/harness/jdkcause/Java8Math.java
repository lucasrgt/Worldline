import java.math.BigInteger;

/**
 * The {@code Math} functions as Java 8 computes them on x86-64: sine, cosine and tangent of an angle up to
 * pi/4 come from the x87 unit (the exact value rounded to 64 bits, then to a double), everything else from the
 * library {@code StrictMath} uses. Java 8 also rounds {@code exp}, {@code log}, {@code log10} and {@code pow} in
 * its own way, which this class does not copy: a case that needs them stays unexplained.
 */
public final class Java8Math {
  private static final int BITS = 140;
  private static final BigInteger ONE = BigInteger.ONE.shiftLeft(BITS);

  private Java8Math() {
  }

  public static double sin(double x) {
    if (!small(x)) return StrictMath.sin(x);
    return rounded(mantissa(x).multiply(series(square(x), 1)), exponent(x) - BITS);
  }

  public static double cos(double x) {
    if (!small(x)) return StrictMath.cos(x);
    return rounded(series(square(x), 0), -BITS);
  }

  public static double tan(double x) {
    if (!small(x)) return StrictMath.tan(x);
    BigInteger ratio = series(square(x), 1).shiftLeft(BITS).divide(series(square(x), 0));
    return rounded(mantissa(x).multiply(ratio), exponent(x) - BITS);
  }

  public static double asin(double x) { return StrictMath.asin(x); }
  public static double acos(double x) { return StrictMath.acos(x); }
  public static double atan(double x) { return StrictMath.atan(x); }
  public static double atan2(double y, double x) { return StrictMath.atan2(y, x); }
  public static double exp(double x) { return StrictMath.exp(x); }
  public static double log(double x) { return StrictMath.log(x); }
  public static double log10(double x) { return StrictMath.log10(x); }
  public static double pow(double x, double y) { return StrictMath.pow(x, y); }

  private static boolean small(double x) {
    return Math.abs(x) <= Math.PI / 4 && Math.abs(x) > 0x1p-60;
  }

  private static BigInteger mantissa(double x) {
    long bits = Double.doubleToRawLongBits(x), low = bits & (1L << 52) - 1 | 1L << 52;
    return BigInteger.valueOf(bits < 0 ? -low : low);
  }

  private static int exponent(double x) {
    return Math.getExponent(x) - 52;
  }

  private static BigInteger square(double x) {
    BigInteger m = mantissa(x);
    int shift = BITS + 2 * exponent(x);
    return shift >= 0 ? m.multiply(m).shiftLeft(shift) : m.multiply(m).shiftRight(-shift);
  }

  /** The Taylor series of cos x (first = 0) or of sin x / x (first = 1) at the squared angle. */
  private static BigInteger series(BigInteger square, int first) {
    BigInteger term = ONE, sum = ONE;
    for (int k = first + 1; term.signum() != 0; k += 2) {
      term = term.multiply(square).shiftRight(BITS).divide(BigInteger.valueOf(-(long) k * (k + 1)));
      sum = sum.add(term);
    }
    return sum;
  }

  /** {@code value * 2^exponent}, rounded half to even to 64 bits and then to a double, as the x87 unit stores it. */
  private static double rounded(BigInteger value, int exponent) {
    BigInteger size = value.abs();
    int cut = size.bitLength() - 64;
    size = cut(size, cut);
    int more = size.bitLength() - 53;
    double result = Math.scalb((double) cut(size, more).longValue(), exponent + cut + more);
    return value.signum() < 0 ? -result : result;
  }

  private static BigInteger cut(BigInteger value, int bits) {
    if (bits <= 0) return value.shiftLeft(-bits);
    BigInteger kept = value.shiftRight(bits), rest = value.subtract(kept.shiftLeft(bits));
    int half = rest.compareTo(BigInteger.ONE.shiftLeft(bits - 1));
    return half > 0 || half == 0 && kept.testBit(0) ? kept.add(BigInteger.ONE) : kept;
  }
}
