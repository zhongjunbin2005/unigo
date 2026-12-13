package com.unigo.mapper;

import com.unigo.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_INTEGRATION_TESTS", matches = "true")
public class UserMapperTest {
    @Autowired
    private UserMapper userMapper;

    @Test
    public void testInsertAndSelect() {
        User user = new User();
        user.setPhone("138" + System.currentTimeMillis());
        user.setPassword("test123");
        user.setNickName("测试用户");

        int rows = userMapper.insert(user);
        System.out.println("插入行数：" + rows);
        System.out.println("自增主键：" + user.getId());

        User selected = userMapper.selectById(user.getId());
        System.out.println("查询结果：" + selected);

        userMapper.deleteById(user.getId());
    }
}
