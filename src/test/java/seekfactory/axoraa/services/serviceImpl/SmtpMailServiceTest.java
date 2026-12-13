package seekfactory.axoraa.services.serviceImpl;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SmtpMailServiceTest {

    private final JavaMailSender sender = mock(JavaMailSender.class);

    @SuppressWarnings("unchecked")
    private SmtpMailService service(String from, String replyTo) {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        return new SmtpMailService(provider, new MockEnvironment(), from, replyTo);
    }

    private SimpleMailMessage sent() {
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender, timeout(5000)).send(captor.capture());
        return captor.getValue();
    }

    @Test
    void sendsFromSupportWithRepliesToSupport() {
        service("SeekFactory Support <seekfactorycn@gmail.com>", "seekfactorycn@gmail.com")
                .send("buyer@example.com", "Verify your SeekFactory email", "body");

        SimpleMailMessage message = sent();
        assertThat(message.getFrom()).isEqualTo("SeekFactory Support <seekfactorycn@gmail.com>");
        assertThat(message.getReplyTo()).isEqualTo("seekfactorycn@gmail.com");
        assertThat(message.getTo()).containsExactly("buyer@example.com");
    }

    @Test
    void blankReplyToLeavesItUnset() {
        service("SeekFactory Support <seekfactorycn@gmail.com>", "  ")
                .send("admin@example.com", "[SeekFactory] alert", "body");

        assertThat(sent().getReplyTo()).isNull();
    }
}
