package me.agustinrh.hookrelay.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "hookrelay.deliveries";
    public static final String WORK_QUEUE = "hookrelay.delivery.work";
    public static final String DLQ = "hookrelay.delivery.dlq";
    public static final String ROUTING_KEY = "delivery";
    public static final String DLQ_ROUTING_KEY = "delivery.dlq";

    @Bean
    DirectExchange deliveryExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    @Bean
    Queue workQueue() {
        return QueueBuilder.durable(WORK_QUEUE).build();
    }

    @Bean
    Queue deadLetterQueue() {
        return QueueBuilder.durable(DLQ).build();
    }

    @Bean
    Binding workBinding(Queue workQueue, DirectExchange deliveryExchange) {
        return BindingBuilder.bind(workQueue).to(deliveryExchange).with(ROUTING_KEY);
    }

    @Bean
    Binding dlqBinding(Queue deadLetterQueue, DirectExchange deliveryExchange) {
        return BindingBuilder.bind(deadLetterQueue).to(deliveryExchange).with(DLQ_ROUTING_KEY);
    }

    @Bean
    MessageConverter jacksonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
