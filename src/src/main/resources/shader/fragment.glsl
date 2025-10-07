#version 330 core

in vec2 vTexCoord;

uniform sampler2D uAlbedo;
uniform int uUseTex;
uniform vec3 uColor;

out vec4 FragColor;

void main()
{
    if (uUseTex == 1)
    {
        // 使用纹理颜色
        FragColor = texture(uAlbedo, vTexCoord) * vec4(uColor, 1.0);
    }
    else
    {
        // 使用材质颜色
        FragColor = vec4(uColor, 1.0);
    }
}
