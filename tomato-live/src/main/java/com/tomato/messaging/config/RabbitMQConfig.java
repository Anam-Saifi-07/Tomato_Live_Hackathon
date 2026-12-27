package com.tomato.messaging.config;

import com.tomato.messaging.MessagingConstants;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

@Configuration
@EnableConfigurationProperties(OutboxProperties.class)
public class RabbitMQConfig {

    // Main exchange
    @Bean
    public TopicExchange tomatoEventsExchange() {

        return new TopicExchange(
                MessagingConstants.TOMATO_EVENTS_EXCHANGE,
                true,
                false
        );
    }

    // Dead letter exchange
    @Bean
    public DirectExchange deadLetterExchange() {

        return new DirectExchange(
                MessagingConstants.DEAD_LETTER_EXCHANGE,
                true,
                false
        );
    }

    // Retry exchange
    @Bean
    public DirectExchange retryExchange() {

        return new DirectExchange(
                MessagingConstants.RETRY_EXCHANGE,
                true,
                false
        );
    }

    // Main dispatch queue
    @Bean
    public Queue dispatchQueue() {

        Map<String, Object> arguments = new HashMap<>();

        arguments.put(
                "x-dead-letter-exchange",
                MessagingConstants.DEAD_LETTER_EXCHANGE
        );

        arguments.put(
                "x-dead-letter-routing-key",
                MessagingConstants.DISPATCH_DLQ_ROUTING_KEY
        );

        return new Queue(
                MessagingConstants.DISPATCH_QUEUE,
                true,
                false,
                false,
                arguments
        );
    }

    // Dead letter queue
    @Bean
    public Queue dispatchDeadLetterQueue() {

        return new Queue(
                MessagingConstants.DISPATCH_DLQ,
                true
        );
    }

    // Retry queue
    @Bean
    public Queue dispatchRetryQueue() {

        Map<String, Object> arguments = new HashMap<>();

        arguments.put(
                "x-message-ttl",
                MessagingConstants.RETRY_DELAY_MS
        );

        arguments.put(
                "x-dead-letter-exchange",
                MessagingConstants.TOMATO_EVENTS_EXCHANGE
        );

        arguments.put(
                "x-dead-letter-routing-key",
                MessagingConstants.ORDER_READY_ROUTING_KEY
        );

        return new Queue(
                MessagingConstants.RETRY_QUEUE,
                true,
                false,
                false,
                arguments
        );
    }

    // Main queue binding
    @Bean
    public Binding dispatchBinding(
            Queue dispatchQueue,
            TopicExchange tomatoEventsExchange
    ) {

        return BindingBuilder
                .bind(dispatchQueue)
                .to(tomatoEventsExchange)
                .with(MessagingConstants.ORDER_READY_ROUTING_KEY);
    }

    // DLQ binding
    @Bean
    public Binding deadLetterBinding(
            Queue dispatchDeadLetterQueue,
            DirectExchange deadLetterExchange
    ) {

        return BindingBuilder
                .bind(dispatchDeadLetterQueue)
                .to(deadLetterExchange)
                .with(MessagingConstants.DISPATCH_DLQ_ROUTING_KEY);
    }

    // Retry queue binding
    @Bean
    public Binding retryBinding(
            Queue dispatchRetryQueue,
            DirectExchange retryExchange
    ) {

        return BindingBuilder
                .bind(dispatchRetryQueue)
                .to(retryExchange)
                .with(MessagingConstants.RETRY_ROUTING_KEY);
    }

    @Bean
    public RabbitAdmin rabbitAdmin(
            ConnectionFactory connectionFactory
    ) {

        return new RabbitAdmin(connectionFactory);
    }
}