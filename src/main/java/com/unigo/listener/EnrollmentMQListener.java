package com.unigo.listener;

import cn.hutool.json.JSONUtil;
import com.rabbitmq.client.Channel;
import com.unigo.config.RabbitMQConfig;
import com.unigo.dto.EnrollmentMessage;
import com.unigo.service.EnrollmentPersistenceService;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.Argument;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;

@Slf4j
@Component
public class EnrollmentMQListener {
    @Resource
    private EnrollmentPersistenceService enrollmentPersistenceService;
    @Resource
    private RedissonClient redissonClient;
    @Resource
    private RabbitTemplate rabbitTemplate;

    @RabbitListener(queuesToDeclare = @Queue(
            name = RabbitMQConfig.ENROLL_QUEUE,
            durable = "true",
            arguments = {
                    @Argument(name = "x-dead-letter-exchange", value = RabbitMQConfig.ENROLL_DLX_EXCHANGE),
                    @Argument(name = "x-dead-letter-routing-key", value = RabbitMQConfig.ENROLL_DEAD_ROUTING_KEY)
            }
    ))
    public void listen(String json, Channel channel, Message message) throws IOException {
        EnrollmentMessage enrollment = JSONUtil.toBean(json, EnrollmentMessage.class);
        long tag = message.getMessageProperties().getDeliveryTag();
        RLock lock = redissonClient.getLock("lock:enroll:" + enrollment.getUserId());

        if (!lock.tryLock()) {
            channel.basicNack(tag, false, true);
            return;
        }

        try {
            enrollmentPersistenceService.createEnrollment(enrollment);
            channel.basicAck(tag, false);
            log.info("报名落库成功，orderNo={}", enrollment.getOrderNo());
        } catch (Exception e) {
            log.error("报名落库失败，orderNo={}", enrollment.getOrderNo(), e);
            Object retryHeader = message.getMessageProperties().getHeaders().get("x-retry-count");
            int retryCount = retryHeader == null ? 0 : ((Number) retryHeader).intValue();
            if (retryCount >= 3) {
                channel.basicNack(tag, false, false);
                log.error("重试已达 3 次，消息进入死信队列，orderNo={}", enrollment.getOrderNo());
            } else {
                int nextCount = retryCount + 1;
                rabbitTemplate.convertAndSend(RabbitMQConfig.ENROLL_QUEUE, json, msg -> {
                    msg.getMessageProperties().setHeader("x-retry-count", nextCount);
                    return msg;
                });
                channel.basicAck(tag, false);
                log.warn("第 {} 次重试，消息已重新入队，orderNo={}", nextCount, enrollment.getOrderNo());
            }
        } finally {
            lock.unlock();
        }
    }
}
