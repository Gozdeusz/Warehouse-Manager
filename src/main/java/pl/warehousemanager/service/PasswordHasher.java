package pl.warehousemanager.service;

import org.mindrot.jbcrypt.BCrypt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** BCrypt hashes of passwords; a password is never stored as such. */
public class PasswordHasher {

    private static final Logger log = LoggerFactory.getLogger(PasswordHasher.class);

    /** A new hash with a random salt. */
    public String hash(String password) {
        return BCrypt.hashpw(password, BCrypt.gensalt());
    }

    /** Whether the password fits the hash; a damaged hash never fits. */
    public boolean matches(String password, String hash) {
        try {
            return BCrypt.checkpw(password, hash);
        } catch (IllegalArgumentException e) {
            log.warn("Stored password hash has an invalid format");
            return false;
        }
    }
}
