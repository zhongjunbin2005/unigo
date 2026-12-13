package com.unigo.listener;

import cn.hutool.json.JSONUtil;
import com.rabbitmq.client.Channel;
import com.unigo.config.RabbitMQConfig;
import com.unigo.dto.EnrollmentMessage;
import com.unigo.service.EnrollmentPersistenceService;
import com.unigo.utils.RedisConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;
import java.util.Arrays;

@Slf4j
@Component
public class DeadLetterMQListener {
    @Resource
    private EnrollmentPersistenceService enrollmentPersistenceService;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private RedisScript<Long> compensateEnrollScript;

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(name = RabbitMQConfig.ENROLL_DEAD_QUEUE, durable = "true"),
            exchange = @Exchange(
                    name = RabbitMQConfig.ENROLL_DLX_EXCHANGE,
                    type = ExchangeTypes.DIRECT,
                    durable = "true"
            ),
            key = RabbitMQConfig.ENROLL_DEAD_ROUTING_KEY
    ))
    public void listen(String json, Channel channel, Message message) throws IOException {
        EnrollmentMessage enrollment = JSONUtil.toBean(json, EnrollmentMessage.class);
        long tag = message.getMessageProperties().getDeliveryTag();

        if (enrollmentPersistenceService.hasEnrollment(enrollment.getUserId(), enrollment.getActivityId())) {
            channel.basicAck(tag, false);
            log.warn("报名已落库，跳过 Redis 补偿，orderNo={}", enrollment.getOrderNo());
            return;
        }

        Long removed = stringRedisTemplate.execute(
                compensateEnrollScript,
                Arrays.asList(
                        RedisConstants.ENROLL_QUOTA_KEY + enrollment.getActivityId(),
                        RedisConstants.ENROLL_ORDER_KEY + enrollment.getActivityId()
                ),
                enrollment.getUserId().toString()
        );

        if (removed == null) {
            channel.basicNack(tag, false, true);
            return;
        }

        channel.basicAck(tag, false);
        log.warn("报名失败，已恢复 Redis 名额并移除防重标记，orderNo={}", enrollment.getOrderNo());
    }
}
