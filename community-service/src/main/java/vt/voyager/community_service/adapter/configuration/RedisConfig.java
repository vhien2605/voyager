package vt.voyager.community_service.adapter.configuration;

import io.lettuce.core.ClientOptions;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;

@Configuration
public class RedisConfig {

  /** Cho giá trị nhị phân (Circle); giá trị chữ vẫn dùng StringRedisTemplate của Boot. */
  @Bean
  RedisTemplate<String, byte[]> binaryRedis(RedisConnectionFactory connections) {
    var template = new RedisTemplate<String, byte[]>();
    template.setConnectionFactory(connections);
    template.setKeySerializer(RedisSerializer.string());
    template.setValueSerializer(RedisSerializer.byteArray());
    return template;
  }

  /** Mất kết nối thì báo lỗi ngay: xếp hàng chờ thì mỗi lệnh tốn 1 giây, một lần gửi có 4 lệnh. */
  @Bean
  LettuceClientOptionsBuilderCustomizer rejectWhileDisconnected() {
    return options ->
        options.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
  }
}
