package com.sky.ferry.controller;

import com.sky.dto.FerryPasswordDTO;
import com.sky.dto.FerryStaffCreateDTO;
import com.sky.dto.FerryUserPageDTO;
import com.sky.dto.FerryUserUpdateDTO;
import com.sky.enumeration.FerryRole;
import com.sky.ferry.security.RequireFerryRole;
import com.sky.ferry.service.FerryAccountService;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.vo.FerryUserVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Api(tags = "用户管理")
@RestController
@RequestMapping("/api/admin/users")
@RequireFerryRole(FerryRole.ADMIN)
@RequiredArgsConstructor
public class FerryUserAdminController {
    private final FerryAccountService accounts;

    @GetMapping
    @ApiOperation("查询用户列表")
    public Result<PageResult<FerryUserVO>> page(FerryUserPageDTO query) {
        return Result.success(accounts.page(query));
    }

    @GetMapping("/{id}")
    @ApiOperation("查询用户详情")
    public Result<FerryUserVO> get(@ApiParam("用户 ID") @PathVariable long id) {
        return Result.success(accounts.profile(id));
    }

    @PostMapping
    @ApiOperation("新增用户")
    public Result<Long> create(@ApiParam("用户新增信息") @RequestBody FerryStaffCreateDTO input) {
        return Result.success(accounts.createStaff(input));
    }

    @PutMapping("/{id}")
    @ApiOperation("更新用户")
    public Result<Void> update(
            @ApiParam("用户 ID") @PathVariable long id,
            @ApiParam("用户更新信息") @RequestBody FerryUserUpdateDTO input) {
        accounts.updateUser(id, input);
        return Result.success();
    }

    @PutMapping("/{id}/password")
    @ApiOperation("重置用户密码")
    public Result<Void> resetPassword(
            @ApiParam("用户 ID") @PathVariable long id,
            @ApiParam("密码信息") @RequestBody FerryPasswordDTO input) {
        accounts.resetPassword(id, input.getNewPassword());
        return Result.success();
    }

    @PutMapping("/{id}/status")
    @ApiOperation("更新用户状态")
    public Result<Void> setEnabled(
            @ApiParam("用户 ID") @PathVariable long id,
            @ApiParam("是否启用用户") @RequestParam boolean enabled) {
        accounts.setEnabled(id, enabled);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @ApiOperation("删除用户")
    public Result<Void> delete(@ApiParam("用户 ID") @PathVariable long id) {
        accounts.deleteUser(id);
        return Result.success();
    }
}
