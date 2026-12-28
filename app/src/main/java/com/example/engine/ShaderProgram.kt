package com.example.engine

import android.opengl.GLES30
import android.util.Log

/**
 * Shader GLSL ES 3.0 PBR-lite com suporte aos 4 materiais de skin:
 *  - Plástico Brilhante (specular alto + Fresnel clearcoat)
 *  - Gilla Original (fosco estilizado)
 *  - Pelúcia (luz envolvente + rim aveludado de fibras)
 *  - Robô (especular metálico intenso + emissão nos olhos)
 * Além de lanterna spotlight dinâmica, neblina atmosférica e água animada.
 */
class ShaderProgram {
    var programId: Int = 0
        private set

    var uMvpMatrix = 0
    var uModelMatrix = 0
    var uCameraPos = 0
    var uColor = 0
    var uShininess = 0
    var uSpecularStrength = 0
    var uRimStrength = 0
    var uEmissive = 0
    var uAlpha = 0
    var uFogColor = 0
    var uFogDistance = 0
    var uLightDir = 0
    var uFlashOn = 0
    var uFlashPos = 0
    var uFlashDir = 0
    var uUseVertexColor = 0

    fun compile() {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        programId = GLES30.glCreateProgram()
        GLES30.glAttachShader(programId, vs)
        GLES30.glAttachShader(programId, fs)
        GLES30.glLinkProgram(programId)
        val status = IntArray(1)
        GLES30.glGetProgramiv(programId, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("ShaderProgram", "Link error: ${GLES30.glGetProgramInfoLog(programId)}")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)

        uMvpMatrix = GLES30.glGetUniformLocation(programId, "uMvpMatrix")
        uModelMatrix = GLES30.glGetUniformLocation(programId, "uModelMatrix")
        uCameraPos = GLES30.glGetUniformLocation(programId, "uCameraPos")
        uColor = GLES30.glGetUniformLocation(programId, "uColor")
        uShininess = GLES30.glGetUniformLocation(programId, "uShininess")
        uSpecularStrength = GLES30.glGetUniformLocation(programId, "uSpecularStrength")
        uRimStrength = GLES30.glGetUniformLocation(programId, "uRimStrength")
        uEmissive = GLES30.glGetUniformLocation(programId, "uEmissive")
        uAlpha = GLES30.glGetUniformLocation(programId, "uAlpha")
        uFogColor = GLES30.glGetUniformLocation(programId, "uFogColor")
        uFogDistance = GLES30.glGetUniformLocation(programId, "uFogDistance")
        uLightDir = GLES30.glGetUniformLocation(programId, "uLightDir")
        uFlashOn = GLES30.glGetUniformLocation(programId, "uFlashOn")
        uFlashPos = GLES30.glGetUniformLocation(programId, "uFlashPos")
        uFlashDir = GLES30.glGetUniformLocation(programId, "uFlashDir")
        uUseVertexColor = GLES30.glGetUniformLocation(programId, "uUseVertexColor")
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e("ShaderProgram", "Compile error ($type): ${GLES30.glGetShaderInfoLog(shader)}")
        }
        return shader
    }

    fun release() {
        if (programId != 0) {
            GLES30.glDeleteProgram(programId)
            programId = 0
        }
    }

    companion object {
        private const val VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec3 aPosition;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec3 aColor;

            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;

            out vec3 vWorldPos;
            out vec3 vWorldNormal;
            out vec3 vVertexColor;

            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
                vWorldPos = worldPos.xyz;
                vWorldNormal = normalize(mat3(uModelMatrix) * aNormal);
                vVertexColor = aColor;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """#version 300 es
            precision mediump float;

            in vec3 vWorldPos;
            in vec3 vWorldNormal;
            in vec3 vVertexColor;

            uniform vec3 uCameraPos;
            uniform vec3 uColor;
            uniform float uShininess;
            uniform float uSpecularStrength;
            uniform float uRimStrength;
            uniform float uEmissive;
            uniform float uAlpha;
            uniform vec3 uFogColor;
            uniform float uFogDistance;
            uniform vec3 uLightDir;
            uniform float uFlashOn;
            uniform vec3 uFlashPos;
            uniform vec3 uFlashDir;
            uniform float uUseVertexColor;

            out vec4 fragColor;

            void main() {
                vec3 N = normalize(vWorldNormal);
                vec3 V = normalize(uCameraPos - vWorldPos);
                vec3 L = normalize(uLightDir);

                vec3 albedo = mix(uColor, vVertexColor, uUseVertexColor);

                // Luz hemisférica (céu esmeralda-azulado vs solo quente)
                float hemi = N.y * 0.5 + 0.5;
                vec3 ambient = mix(vec3(0.11, 0.16, 0.14), vec3(0.42, 0.56, 0.54), hemi) * albedo;

                // Difusa principal (sol dourado)
                float ndl = max(dot(N, L), 0.0);
                vec3 diffuse = albedo * vec3(1.05, 0.96, 0.82) * ndl * 0.92;

                // Especular Blinn-Phong (Verniz brilhante / Robô metálico)
                vec3 H = normalize(L + V);
                float spec = pow(max(dot(N, H), 0.0), max(uShininess, 1.0)) * uSpecularStrength;
                vec3 specular = vec3(1.0, 0.98, 0.90) * spec;

                // Fresnel rim (efeito aveludado na Pelúcia e reflexo plástico/metálico)
                float fresnel = pow(1.0 - max(dot(N, V), 0.0), 2.8);
                vec3 rim = albedo * fresnel * uRimStrength * 0.85;

                // Lanterna dinâmica (cone spotlight)
                vec3 flashLight = vec3(0.0);
                if (uFlashOn > 0.5) {
                    vec3 toFrag = vWorldPos - uFlashPos;
                    float d = length(toFrag);
                    vec3 dirToFrag = toFrag / max(d, 0.001);
                    float spot = smoothstep(0.72, 0.96, dot(dirToFrag, normalize(uFlashDir)));
                    float atten = 1.0 / (1.0 + d * d * 0.025);
                    float fn = max(dot(N, -dirToFrag), 0.0);
                    flashLight = albedo * vec3(1.4, 1.28, 0.95) * spot * atten * fn * 2.1;
                }

                // Emissão (olhos do Robô, cristais, beacon do laboratório)
                vec3 emission = albedo * uEmissive * 1.15;

                vec3 lit = ambient + diffuse + specular + rim + flashLight + emission;

                // Neblina atmosférica suave (distância controlada pela qualidade gráfica)
                float dist = length(uCameraPos - vWorldPos);
                float fogFactor = clamp((dist - uFogDistance * 0.28) / max(uFogDistance * 0.72, 1.0), 0.0, 1.0);
                vec3 finalColor = mix(lit, uFogColor, fogFactor * fogFactor);

                fragColor = vec4(finalColor, uAlpha);
            }
        """
    }
}
