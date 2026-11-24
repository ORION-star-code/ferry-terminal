package com.sky.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "sky.alioss")
@Data
public class AliOssProperties {

    //进行文件上传处理的配置
    private String endpoint;
    private String accessKeyId;
    private String accessKeySecret;
    private String bucketName;

}
