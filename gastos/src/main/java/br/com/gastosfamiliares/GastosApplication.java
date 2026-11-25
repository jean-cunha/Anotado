package br.com.gastosfamiliares;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

// Sem o UserDetailsService automático: o login é feito pelo AuthController com JWT.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class GastosApplication {

    public static void main(String[] args) {
        SpringApplication.run(GastosApplication.class, args);
    }
}
