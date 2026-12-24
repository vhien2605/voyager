package vt.voyager.user_service.application.usecase;

import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.SyncEmailCommand;
import vt.voyager.user_service.application.port.inbound.EmailSyncPort;
import vt.voyager.user_service.domain.exception.IdentityProviderUnavailableException;
import vt.voyager.user_service.domain.port.IdentityProviderPort;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.EmailChange;
import vt.voyager.user_service.domain.value.UserId;

/**
 * Keycloak quyết định email. Token khác giá trị đã lưu chỉ là dấu hiệu để hỏi lại: token cũ còn
 * sống 5 phút nên không được ghi thẳng.
 */
@RequiredArgsConstructor
public class EmailSyncUseCase implements EmailSyncPort {
  private static final System.Logger LOG = System.getLogger(EmailSyncUseCase.class.getName());

  /** Số hồ sơ cũ nối đuôi nhau tối đa được sửa trong một lần. */
  private static final int MAX_CHAIN = 5;

  private final ProfileRepository profiles;
  private final IdentityProviderPort identityProvider;

  @Override
  public String syncEmail(SyncEmailCommand command) {
    String claimed = command.email();
    if (claimed == null) {
      return null;
    }
    UserId userId = new UserId(command.userId());
    Optional<String> stored = profiles.findEmail(userId);
    boolean upToDate =
        stored.map(claimed::equals).orElseGet(() -> profiles.findUserIdByEmail(claimed).isEmpty());
    if (upToDate) {
      return claimed;
    }
    try {
      Optional<String> current = identityProvider.emailOf(userId);
      current
          .filter(email -> !stored.map(email::equals).orElse(false))
          .ifPresent(email -> take(userId, stored.orElse(null), email));
      return current.orElse(claimed);
    } catch (IdentityProviderUnavailableException e) {
      LOG.log(Level.WARNING, "Chưa hỏi được email ở Keycloak, giữ email đã lưu");
      return claimed;
    }
  }

  /** Lấy {@code wanted} cho {@code userId}, sửa luôn các hồ sơ cũ còn đang giữ nó. */
  private void take(UserId userId, String stored, String wanted) {
    var changes = new ArrayList<EmailChange>();
    if (stored != null) {
      changes.add(new EmailChange(userId, stored, wanted));
    }
    var seen = new HashSet<UserId>();
    seen.add(userId);
    String address = wanted;
    Optional<UserId> holder = profiles.findUserIdByEmail(address);
    // Gặp lại người đã xét là các địa chỉ đổi vòng cho nhau.
    while (holder.isPresent() && seen.add(holder.get())) {
      if (seen.size() > MAX_CHAIN) {
        return;
      }
      Optional<String> theirs = identityProvider.emailOf(holder.get());
      if (theirs.isEmpty()) {
        changes.add(EmailChange.released(holder.get(), address));
        break;
      }
      if (theirs.get().equals(address)) {
        return;
      }
      changes.add(new EmailChange(holder.get(), address, theirs.get()));
      address = theirs.get();
      holder = profiles.findUserIdByEmail(address);
    }
    if (!changes.isEmpty()) {
      // Thua một request khác thì thôi, lần đọc sau so lại.
      profiles.changeEmails(changes);
    }
  }
}
