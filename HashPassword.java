import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Utility to generate a PBKDF2 hash for credentials.json.
 * Usage: java HashPassword <password>
 * Copy the output into credentials.json as the password_hash value.
 */
public class HashPassword {
  public static void main(String[] args) throws Exception {
    if (args.length != 1) {
      System.err.println("Usage: java HashPassword <password>");
      System.exit(1);
    }
    String password = args[0];
    int iterations = 100000;
    byte[] salt = new byte[16];
    new SecureRandom().nextBytes(salt);
    PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, 256);
    SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
    byte[] hash = skf.generateSecret(spec).getEncoded();
    String result = iterations + ":" + Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(hash);
    System.out.println(result);
  }
}
