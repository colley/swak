package com.swak.license.config;

import com.swak.common.util.NetUtils;
import com.swak.core.support.SpringBeanFactory;
import com.swak.license.Messages;
import com.swak.license.api.License;
import com.swak.license.api.LicenseValidationException;
import com.swak.license.spi.config.LicenseCheckExtra;
import com.swak.license.spi.config.LicenseVerifyContext;
import org.apache.commons.collections4.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static com.swak.license.Messages.message;


public class LicenseContextHolder {


    protected LicenseContextHolder() {
    }

    public static License getLicense() {
        LicenseRegistry licenseRegistry = SpringBeanFactory.getBean(LicenseRegistry.class);
        if (Objects.isNull(licenseRegistry)) {
            return LicenseVerifyContext.getLicenseContext();
        }
        return Optional.ofNullable(licenseRegistry.getLicense()).orElse(LicenseVerifyContext.getLicenseContext());
    }

    public static LicenseCheckExtra getLicenseExtra() {
        LicenseRegistry licenseRegistry = SpringBeanFactory.getBean(LicenseRegistry.class);
        if (Objects.isNull(licenseRegistry)) {
            return LicenseVerifyContext.getLicenseCheckExtra();
        }
        return Optional.ofNullable(licenseRegistry.getLicenseExtra()).orElse(LicenseVerifyContext.getLicenseCheckExtra());
    }


    public static void validateMacIp() throws LicenseValidationException {
        License license = getLicense();
        if (Objects.isNull(license)) {
            throw new LicenseValidationException(message(Messages.LICENSE_EXPIRED));
        }
        validateMacIp(license, getLicenseExtra());
    }

    public static void validateMac() throws LicenseValidationException {
        License license = getLicense();
        if (Objects.isNull(license)) {
            throw new LicenseValidationException(message(Messages.LICENSE_EXPIRED));
        }
        validateMac(license, getLicenseExtra());
    }

    public static void validateIp() throws LicenseValidationException {
        License license = getLicense();
        if (Objects.isNull(license)) {
            throw new LicenseValidationException(message(Messages.LICENSE_EXPIRED));
        }
        validateIp(license, getLicenseExtra());
    }

    private static void validateMac(License license, LicenseCheckExtra licenseCheckExtra) throws LicenseValidationException {
        //当前服务器真实的参数信息
        licenseCheckExtra = resolveExtra(licenseCheckExtra);
        List<String> macAddressList = NetUtils.getMacAddress();
        List<String> expectedMacAddress = licenseCheckExtra.getMacAddress();
        if (CollectionUtils.isNotEmpty(expectedMacAddress)) {
            if (checkAddress(expectedMacAddress, macAddressList)) {
                throw new LicenseValidationException(message(Messages.LICENSE_MAC_ADDRESS), license);
            }
        }
    }

    private static void validateIp(License license, LicenseCheckExtra licenseCheckExtra) throws LicenseValidationException {
        //当前服务器真实的参数信息
        licenseCheckExtra = resolveExtra(licenseCheckExtra);
        List<String> ipAddressList = NetUtils.getIpAddress();
        List<String> expectedIpAddress = licenseCheckExtra.getIpAddress();
        if (CollectionUtils.isNotEmpty(expectedIpAddress)) {
            if (checkAddress(expectedIpAddress, ipAddressList)) {
                throw new LicenseValidationException(message(Messages.LICENSE_IP_ADDRESS), license);
            }
        }
    }

    private static void validateMacIp(License license, LicenseCheckExtra licenseCheckExtra) throws LicenseValidationException {
        //当前服务器真实的参数信息
        licenseCheckExtra = resolveExtra(licenseCheckExtra);
        List<String> ipAddressList = NetUtils.getIpAddress();
        List<String> macAddressList = NetUtils.getMacAddress();
        List<String> expectedIpAddress = licenseCheckExtra.getIpAddress();
        List<String> expectedMacAddress = licenseCheckExtra.getMacAddress();
        if (CollectionUtils.isNotEmpty(expectedIpAddress)) {
            if (checkAddress(expectedIpAddress, ipAddressList)) {
                throw new LicenseValidationException(message(Messages.LICENSE_IP_ADDRESS), license);
            }
        }
        if (CollectionUtils.isNotEmpty(expectedMacAddress)) {
            if (checkAddress(expectedMacAddress, macAddressList)) {
                throw new LicenseValidationException(message(Messages.LICENSE_MAC_ADDRESS), license);
            }
        }
    }

    /**
     * 证书里可能根本没有扩展信息（例如直接走 {@code install} 而不带 extra），
     * 这时按「无 IP/MAC 约束」处理；不能把 null 传下去让校验流程抛 NPE。
     */
    private static LicenseCheckExtra resolveExtra(LicenseCheckExtra licenseCheckExtra) {
        if (Objects.nonNull(licenseCheckExtra)) {
            return licenseCheckExtra;
        }
        LicenseCheckExtra extra = getLicenseExtra();
        return Objects.isNull(extra) ? new LicenseCheckExtra() : extra;
    }

    private static boolean checkAddress(List<String> expectedList, List<String> serverList) {
        if (CollectionUtils.isEmpty(serverList) || CollectionUtils.isEmpty(expectedList)) {
            return true;
        }
        for (String expected : expectedList) {
            if (Objects.isNull(expected)) {
                continue;
            }
            // 证书里的地址可能是大写、带空白或大小写混写，归一化后再比较，
            // 否则同一块网卡的 AA-BB-CC 与 aa-bb-cc 会被判成不匹配
            String target = expected.trim();
            for (String server : serverList) {
                if (Objects.nonNull(server) && target.equalsIgnoreCase(server.trim())) {
                    return false;
                }
            }
        }
        return true;
    }
}