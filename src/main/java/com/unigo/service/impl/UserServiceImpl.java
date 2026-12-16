package com.unigo.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.lang.UUID;
import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.unigo.dto.LoginFormDTO;
import com.unigo.dto.UserDTO;
import com.unigo.entity.User;
import com.unigo.mapper.UserMapper;
import com.unigo.service.UserService;
import com.unigo.utils.RedisConstants;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
public class UserServiceImpl implements UserService {
    private static final String SALT = "unigo";

    @Resource
    private UserMapper userMapper;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public String login(LoginFormDTO loginForm) {
        String phone = loginForm.getPhone();
        String password = loginForm.getPassword();

        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getPhone, phone));
        if (user == null) {
            throw new IllegalArgumentException("手机号或密码错误");
        }

        String encryptedPassword = DigestUtil.md5Hex(password + SALT);
        if (!encryptedPassword.equals(user.getPassword())) {
            throw new IllegalArgumentException("手机号或密码错误");
        }

        UserDTO userDTO = new UserDTO();
        userDTO.setId(user.getId());
        userDTO.setNickName(user.getNickName());
        userDTO.setIcon(user.getIcon());

        String token = UUID.randomUUID().toString(true);
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fieldName, fieldValue) ->
                                fieldValue == null ? null : fieldValue.toString()));
        String key = RedisConstants.LOGIN_USER_KEY + token;
        stringRedisTemplate.opsForHash().putAll(key, userMap);
        stringRedisTemplate.expire(key, RedisConstants.LOGIN_USER_TTL, TimeUnit.MINUTES);
        return token;
    }

    @Override
    public void register(LoginFormDTO registerForm) {
        String phone = registerForm.getPhone();
        String password = registerForm.getPassword();
        if (phone == null || phone.trim().isEmpty()) {
            throw new IllegalArgumentException("手机号不能为空");
        }
        if (password == null || password.trim().isEmpty()) {
            throw new IllegalArgumentException("密码不能为空");
        }

        User exists = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getPhone, phone));
        if (exists != null) {
            throw new IllegalArgumentException("手机号已注册");
        }

        User user = new User();
        user.setPhone(phone);
        user.setPassword(DigestUtil.md5Hex(password + SALT));
        user.setNickName("用户" + phone.substring(phone.length() - 4));
        userMapper.insert(user);
    }
}
