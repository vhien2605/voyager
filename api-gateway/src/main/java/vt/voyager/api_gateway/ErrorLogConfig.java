package vt.voyager.api_gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.web.WebProperties;
import org.springframework.boot.webflux.autoconfigure.error.DefaultErrorWebExceptionHandler;
import org.springframework.boot.webflux.error.ErrorAttributes;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;

/**
 * Trình xử lý lỗi mặc định của Boot, chỉ khác dòng log 500: bản gốc ghi cả query string, trong đó có
 * thể có ticket của /ws. Dựng giống ErrorWebFluxAutoConfiguration vì Boot chỉ mở logError cho lớp
 * con.
 */
@Configuration
class ErrorLogConfig {

  private static final Logger LOG = LoggerFactory.getLogger(ErrorLogConfig.class);

  @Bean
  @Order(-1)
  ErrorWebExceptionHandler errorWebExceptionHandler(
      ErrorAttributes attributes,
      WebProperties web,
      ServerCodecConfigurer codecs,
      ApplicationContext context) {
    var handler =
        new DefaultErrorWebExceptionHandler(
            attributes, web.getResources(), web.getError(), context) {
          @Override
          protected void logError(ServerRequest request, ServerResponse response, Throwable error) {
            if (response.statusCode().isSameCodeAs(HttpStatus.INTERNAL_SERVER_ERROR)) {
              LOG.error(
                  "{}500 cho {} \"{}\"",
                  request.exchange().getLogPrefix(),
                  request.method(),
                  request.path(),
                  error);
            }
          }
        };
    handler.setMessageWriters(codecs.getWriters());
    handler.setMessageReaders(codecs.getReaders());
    return handler;
  }
}
