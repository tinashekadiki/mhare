package zw.ac.uz.emhare.finance.payment.provider;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * @author Tinashe K
 */
@Configuration
@EnableConfigurationProperties({CbzIveriLiteProperties.class, EcoCashSettings.class})
public class ApplicationPaymentProviderConfiguration {}
