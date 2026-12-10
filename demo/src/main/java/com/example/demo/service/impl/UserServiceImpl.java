package com.example.demo.service.impl;


import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.common.BusinessException;
import com.example.demo.entity.User;
import com.example.demo.mapper.TodoMapper;
import com.example.demo.mapper.UserMapper;
import com.example.demo.service.UserService;
import com.example.demo.utils.JWTUtils;

@Service 
public class UserServiceImpl implements UserService {
    private final UserMapper userMapper;
    private final TodoMapper todoMapper;
    private final PasswordEncoder passwordEncoder;
    private final JWTUtils jwtUtils;

    public UserServiceImpl(UserMapper userMapper, TodoMapper todoMapper,
                           PasswordEncoder passwordEncoder, JWTUtils jwtUtils) {
        this.userMapper = userMapper;
        this.todoMapper = todoMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtils = jwtUtils;
    }
    
    //注册
    @Override 
    public void register(String name, String password) {
        //查重
        if(userMapper.findByName(name) != null) {
            throw new BusinessException(409, "用户名已存在");
        }
        //新增用户,密码存为 BCrypt 密文
        User user = new User();
        user.setName(name); 
        user.setPassword(passwordEncoder.encode(password)); 
        try {
            int rows = userMapper.insertUser(user);
            //影响行数不是 1 说明写库失败,不能当成功返回
            if (rows != 1) {
                throw new BusinessException(500, "注册失败，请稍后重试");
            }
        } catch (DuplicateKeyException e) {
            //并发下查重可能同时通过,最终由数据库唯一约束兜底 DuplicateKeyException翻译数据库唯一约束异常
            throw new BusinessException(409, "用户名已存在");
        }
    }

    //登录
    @Override
    public String login(String name, String password) {
        //查找用户名
        User user = userMapper.findByName(name);
        if(user == null) {
            throw new BusinessException(401, "用户不存在");
        }
        //验证密码:用 matches 比对密文
        if(!passwordEncoder.matches(password, user.getPassword())) {
            throw new BusinessException(401, "用户名或密码错误");
        }
        //登录成功:签发 token,并把当前版本号写进 token
        int version = (user.getTokenVersion() == null) ? 0 : user.getTokenVersion();
        return jwtUtils.generateToken(user.getId(), version);
    }

    //退出登录:版本号 +1,旧 token 立即失效
    @Override
    public void logout(Integer userId) {
        int rows = userMapper.bumpTokenVersion(userId);
        if (rows != 1) {
            throw new BusinessException(404, "用户不存在");
        }
    }

    //根据id查找用户(前端展示用户信息)
    @Override
    public User findById(Integer id) {
        //查找用户
        User user = userMapper.findById(id);
        //校验用户是否存在
        if(user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        //返回用户对象(密码/版本号已由 @JsonIgnore 排除)
        return user;
    }

    //修改用户名
    @Override
    @Transactional
    public User updateProfile(Integer id, String name) {
        //用户必须存在
        User user = userMapper.findById(id);
        if(user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        //重名校验:改成自己原来的名字不算重名
        User exist = userMapper.findByName(name);
        if(exist != null && !exist.getId().equals(id)) {
            throw new BusinessException(409, "用户名已存在");
        }
        //只更新用户名这一列
        try {
            int rows = userMapper.updateName(id, name);
            if (rows != 1) {
                throw new BusinessException(404, "用户不存在");
            }
        } catch (DuplicateKeyException e) {
            //并发改名撞唯一约束
            throw new BusinessException(409, "用户名已存在");
        }
        User updated = userMapper.findById(id);
        if (updated == null) {
            throw new BusinessException(404, "用户不存在");
        }
        return updated;
    }

    //修改密码
    @Override
    @Transactional
    public void updatePassword(Integer id, String oldPassword, String newPassword) {
        //查找用户
        User user = userMapper.findById(id);
        if(user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        //验证旧密码
        if(!passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw new BusinessException(400, "旧密码错误");
        }
        //校验新密码长度
        if(newPassword.length() < 6) {
            throw new BusinessException(400, "新密码长度不能小于6位");
        }
        if(newPassword.length() > 64) {
            throw new BusinessException(400, "新密码长度不能超过64位");
        }
        //更新密码:存新密文
        user.setPassword(passwordEncoder.encode(newPassword));
        int rows = userMapper.updateUser(user);
        if (rows != 1) {
            throw new BusinessException(500, "修改密码失败，请稍后重试");
        }
        //改密后让旧 token 全部失效,强制重新登录
        if (userMapper.bumpTokenVersion(id) != 1) {
            //版本号没更新说明旧 token 还能用,必须回滚密码修改
            throw new BusinessException(500, "修改密码失败，请稍后重试");
        }
    } 

    //注销账号:先删待办,再删用户(同一事务)
    @Override
    @Transactional
    public void deleteAccount(Integer id) {
        User user = userMapper.findById(id);
        if(user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        todoMapper.deleteByUserId(id);
        if (userMapper.deleteUser(id) != 1) {
            //同一事务内抛异常会回滚上面的待办删除
            throw new BusinessException(500, "注销账号失败，请稍后重试");
        }
    }
}