#include <jni.h>
#include <GLES2/gl2.h>
#include <android/log.h>
#include <algorithm>
#include <array>
#include <cmath>

namespace {
constexpr const char* TAG = "IsaacNativeEngine";
GLuint program = 0;
GLint positionLocation = -1;
GLint colorLocation = -1;
float playerX = 0.0f, playerY = 0.0f;
float inputX = 0.0f, inputY = 0.0f;
float shotTimer = 0.0f, shotX = 1.0f, shotY = 0.0f;

const char* vertexShaderSource =
    "attribute vec2 aPosition; void main() { gl_Position = vec4(aPosition, 0.0, 1.0); }";
const char* fragmentShaderSource =
    "precision mediump float; uniform vec4 uColor; void main() { gl_FragColor = uColor; }";

GLuint compileShader(GLenum type, const char* source) {
    GLuint shader = glCreateShader(type);
    glShaderSource(shader, 1, &source, nullptr);
    glCompileShader(shader);
    GLint ok = GL_FALSE;
    glGetShaderiv(shader, GL_COMPILE_STATUS, &ok);
    if (ok != GL_TRUE) {
        std::array<char, 512> log{};
        glGetShaderInfoLog(shader, static_cast<GLsizei>(log.size()), nullptr, log.data());
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Shader compile failed: %s", log.data());
        glDeleteShader(shader);
        return 0;
    }
    return shader;
}

void draw(GLenum mode, const float* vertices, GLsizei count,
          float r, float g, float b, float a = 1.0f) {
    glUniform4f(colorLocation, r, g, b, a);
    glVertexAttribPointer(static_cast<GLuint>(positionLocation), 2, GL_FLOAT,
                          GL_FALSE, 0, vertices);
    glEnableVertexAttribArray(static_cast<GLuint>(positionLocation));
    glDrawArrays(mode, 0, count);
}

void circle(float x, float y, float radius, float r, float g, float b) {
    std::array<float, 68> vertices{};
    vertices[0] = x; vertices[1] = y;
    for (int i = 0; i <= 32; ++i) {
        const float angle = static_cast<float>(i) * 6.28318530718f / 32.0f;
        vertices[2 + i * 2] = x + std::cos(angle) * radius;
        vertices[3 + i * 2] = y + std::sin(angle) * radius;
    }
    draw(GL_TRIANGLE_FAN, vertices.data(), 34, r, g, b);
}
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeGameActivity_nativeSurfaceCreated(JNIEnv*, jobject) {
    const GLuint vs = compileShader(GL_VERTEX_SHADER, vertexShaderSource);
    const GLuint fs = compileShader(GL_FRAGMENT_SHADER, fragmentShaderSource);
    if (!vs || !fs) return;
    program = glCreateProgram();
    glAttachShader(program, vs); glAttachShader(program, fs);
    glBindAttribLocation(program, 0, "aPosition");
    glLinkProgram(program);
    glDeleteShader(vs); glDeleteShader(fs);
    GLint linked = GL_FALSE;
    glGetProgramiv(program, GL_LINK_STATUS, &linked);
    if (linked != GL_TRUE) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Shader program link failed");
        glDeleteProgram(program); program = 0; return;
    }
    positionLocation = glGetAttribLocation(program, "aPosition");
    colorLocation = glGetUniformLocation(program, "uColor");
    glDisable(GL_DEPTH_TEST);
    glClearColor(0.055f, 0.065f, 0.075f, 1.0f);
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeGameActivity_nativeResize(JNIEnv*, jobject, jint width, jint height) {
    glViewport(0, 0, std::max(1, static_cast<int>(width)), std::max(1, static_cast<int>(height)));
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeGameActivity_nativeSetInput(JNIEnv*, jobject, jfloat x, jfloat y, jboolean shoot) {
    inputX = std::clamp(static_cast<float>(x), -1.0f, 1.0f);
    inputY = std::clamp(static_cast<float>(y), -1.0f, 1.0f);
    if (shoot == JNI_TRUE) {
        const float magnitude = std::sqrt(inputX * inputX + inputY * inputY);
        shotX = magnitude > 0.1f ? inputX / magnitude : 1.0f;
        shotY = magnitude > 0.1f ? -inputY / magnitude : 0.0f;
        shotTimer = 0.22f;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeGameActivity_nativeSetPlayer(JNIEnv*, jobject, jfloat x, jfloat y) {
    playerX = std::clamp(static_cast<float>(x), -0.88f, 0.88f);
    playerY = std::clamp(static_cast<float>(y), -0.88f, 0.88f);
}
extern "C" JNIEXPORT jfloat JNICALL
Java_com_mage241_isaacandroid_NativeGameActivity_nativeGetPlayerX(JNIEnv*, jobject) { return playerX; }
extern "C" JNIEXPORT jfloat JNICALL
Java_com_mage241_isaacandroid_NativeGameActivity_nativeGetPlayerY(JNIEnv*, jobject) { return playerY; }

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeGameActivity_nativeRender(JNIEnv*, jobject, jfloat deltaSeconds) {
    glClear(GL_COLOR_BUFFER_BIT);
    if (!program) return;
    const float dt = std::clamp(static_cast<float>(deltaSeconds), 0.0f, 0.05f);
    playerX = std::clamp(playerX + inputX * dt * 0.95f, -0.88f, 0.88f);
    playerY = std::clamp(playerY - inputY * dt * 0.95f, -0.88f, 0.88f);
    shotTimer = std::max(0.0f, shotTimer - dt);
    glUseProgram(program);

    std::array<float, 88> grid{};
    int cursor = 0;
    for (int i = 0; i <= 10; ++i) {
        const float p = -1.0f + static_cast<float>(i) * 0.2f;
        grid[cursor++] = p; grid[cursor++] = -1.0f;
        grid[cursor++] = p; grid[cursor++] = 1.0f;
        grid[cursor++] = -1.0f; grid[cursor++] = p;
        grid[cursor++] = 1.0f; grid[cursor++] = p;
    }
    draw(GL_LINES, grid.data(), 44, 0.16f, 0.19f, 0.20f);
    // Original placeholder geometry only; no game-owned art or assets.
    circle(playerX, playerY, 0.065f, 0.94f, 0.73f, 0.34f);
    circle(playerX - 0.018f, playerY + 0.012f, 0.009f, 0.10f, 0.11f, 0.12f);
    circle(playerX + 0.018f, playerY + 0.012f, 0.009f, 0.10f, 0.11f, 0.12f);
    if (shotTimer > 0.0f)
        circle(playerX + shotX * 0.17f, playerY + shotY * 0.17f, 0.025f, 0.40f, 0.83f, 0.96f);
}
