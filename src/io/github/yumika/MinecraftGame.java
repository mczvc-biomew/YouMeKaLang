package io.github.yumika;

import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Random;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;

/**
 * A compact Minecraft-inspired voxel sandbox engine.
 *
 * YouMeKa owns the frame callback and player-controller logic. This class
 * provides the LWJGL window, GPU mesh, voxel storage, collision and block raycast.
 */
public final class MinecraftGame {
  private static final int WORLD_X = 64;
  private static final int WORLD_Y = 24;
  private static final int WORLD_Z = 64;
  private static final float PLAYER_RADIUS = 0.30f;
  private static final float PLAYER_HEIGHT = 1.80f;
  private static final float EYE_HEIGHT = 1.62f;
  private static final float FOG_R = 0.56f;
  private static final float FOG_G = 0.76f;
  private static final float FOG_B = 0.94f;

  private static final byte AIR = 0;
  public static final int GRASS = 1;
  public static final int DIRT = 2;
  public static final int STONE = 3;
  public static final int WOOD = 4;
  public static final int LEAVES = 5;
  public static final int SAND = 6;

  private static final int[][] NEIGHBORS = {
      {0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}
  };
  private static final float[][][] FACE_CORNERS = {
      {{0,1,0},{1,1,0},{1,1,1},{0,1,1}}, // top
      {{0,0,1},{1,0,1},{1,0,0},{0,0,0}}, // bottom
      {{1,0,0},{1,0,1},{1,1,1},{1,1,0}}, // +x
      {{0,0,1},{0,0,0},{0,1,0},{0,1,1}}, // -x
      {{1,0,1},{0,0,1},{0,1,1},{1,1,1}}, // +z
      {{0,0,0},{1,0,0},{1,1,0},{0,1,0}}  // -z
  };
  private static final int[] TRIANGLE_CORNERS = {0, 1, 2, 0, 2, 3};
  private static final float[] FACE_LIGHT = {1.00f, 0.48f, 0.82f, 0.72f, 0.90f, 0.68f};
  private static final float[] COLOR_GRASS = {0.35f, 0.66f, 0.24f};
  private static final float[] COLOR_DIRT = {0.48f, 0.30f, 0.16f};
  private static final float[] COLOR_STONE = {0.52f, 0.55f, 0.58f};
  private static final float[] COLOR_WOOD = {0.48f, 0.31f, 0.16f};
  private static final float[] COLOR_LEAVES = {0.18f, 0.48f, 0.17f};
  private static final float[] COLOR_SAND = {0.78f, 0.70f, 0.47f};

  private final byte[][][] blocks = new byte[WORLD_X][WORLD_Y][WORLD_Z];
  private final int[][] heightMap = new int[WORLD_X][WORLD_Z];
  private final boolean[] keys = new boolean[GLFW_KEY_LAST + 1];
  private final boolean[] previousKeys = new boolean[GLFW_KEY_LAST + 1];
  private final boolean[] mouseButtons = new boolean[8];
  private final boolean[] previousMouseButtons = new boolean[8];

  private static final int[] TRACKED_KEYS = {
      GLFW_KEY_W,
      GLFW_KEY_A,
      GLFW_KEY_S,
      GLFW_KEY_D,
      GLFW_KEY_SPACE,
      GLFW_KEY_LEFT_SHIFT,
      GLFW_KEY_ESCAPE,

      GLFW_KEY_1,
      GLFW_KEY_2,
      GLFW_KEY_3,
      GLFW_KEY_4,
      GLFW_KEY_5,
      GLFW_KEY_6
  };

  private long window;
  private GLFWErrorCallback errorCallback;
  private int width = 1280;
  private int height = 720;
  private int worldVao;
  private int worldVbo;
  private int worldProgram;
  private int crosshairVao;
  private int crosshairVbo;
  private int crosshairProgram;
  private int projectionLocation;
  private int viewLocation;
  private int fogColorLocation;
  private int fogDensityLocation;
  private int worldVertexCount;
  private boolean meshDirty = true;
  private boolean initialized;
  private boolean glfwStarted;
  private boolean glReady;
  private boolean firstMouse = true;
  private double lastMouseX;
  private double lastMouseY;
  private double mouseDeltaX;
  private double mouseDeltaY;
  private double lastFrameTime;
  private double deltaTime;
  private double lastTitleUpdate;
  private int selectedBlockType = GRASS;

  private double playerX;
  private double playerY;
  private double playerZ;
  private double yaw = 0.0;
  private double pitch = -0.12;
  private double verticalVelocity;
  private boolean onGround;

  private final FloatBuffer projectionBuffer = directFloats(16);
  private final FloatBuffer viewBuffer = directFloats(16);

  public MinecraftGame() {
    generateWorld();
  }

  @FunctionalInterface
  public interface FrameUpdate {
    void update(MinecraftGame game, double deltaTime);
  }

  /** Run the native game loop and invoke the supplied YouMeKa callback each frame. */
  public void run(FrameUpdate update) {
    if (update == null) throw new IllegalArgumentException("FrameUpdate callback cannot be null.");
    try {
      initialize();
      lastFrameTime = glfwGetTime();
      while (!glfwWindowShouldClose(window)) {
        glfwPollEvents();
        readInput();

        double now = glfwGetTime();
        deltaTime = Math.min(0.05, Math.max(0.0, now - lastFrameTime));
        lastFrameTime = now;

        if (keyDown(GLFW_KEY_ESCAPE)) glfwSetWindowShouldClose(window, true);
        update.update(this, deltaTime);
        render();
        glfwSwapBuffers(window);

        System.arraycopy(keys, 0, previousKeys, 0, keys.length);
        System.arraycopy(mouseButtons, 0, previousMouseButtons, 0, mouseButtons.length);
      }
    } finally {
      destroy();
    }
  }

  public boolean keyDown(int key) {
    return key >= 0 && key < keys.length && keys[key];
  }

  public boolean keyPressed(int key) {
    return key >= 0 && key < keys.length && keys[key] && !previousKeys[key];
  }

  public boolean mouseDown(int button) {
    return button >= 0 && button < mouseButtons.length && mouseButtons[button];
  }

  public boolean mousePressed(int button) {
    return button >= 0 && button < mouseButtons.length
        && mouseButtons[button] && !previousMouseButtons[button];
  }

  public double mouseDX() { return mouseDeltaX; }
  public double mouseDY() { return mouseDeltaY; }
  public double deltaTime() { return deltaTime; }
  public double yaw() { return yaw; }
  public double pitch() { return pitch; }
  public double playerX() { return playerX; }
  public double playerY() { return playerY; }
  public double playerZ() { return playerZ; }
  public double verticalVelocity() { return verticalVelocity; }
  public boolean onGround() { return onGround; }

  public void setView(double newYaw, double newPitch) {
    yaw = newYaw;
    pitch = Math.max(-1.52, Math.min(1.52, newPitch));
  }

  public void setVerticalVelocity(double velocity) {
    verticalVelocity = Math.max(-45.0, Math.min(45.0, velocity));
  }

  /** Move the player with voxel collision. Arguments are world-space metres/blocks. */
  public void movePlayer(double dx, double dy, double dz) {
    onGround = false;
    moveAxis(0, dx);
    moveAxis(2, dz);
    moveAxis(1, dy);
  }

  public void setSelectedBlockType(int blockType) {
    if (blockType >= GRASS && blockType <= SAND) selectedBlockType = blockType;
  }

  public int selectedBlockType() { return selectedBlockType; }

  public void requestClose() {
    if (window != 0L) glfwSetWindowShouldClose(window, true);
  }

  /** Remove the first block hit by the centre-screen ray. */
  public boolean mineBlock() {
    int[] hit = raycast();
    if (hit == null) return false;
    if (hit[1] <= 0) return false;
    setBlock(hit[0], hit[1], hit[2], AIR);
    return true;
  }

  /** Place a block in the air cell immediately before the ray's first hit. */
  public boolean placeBlock(int blockType) {
    if (blockType < GRASS || blockType > SAND) return false;
    int[] hit = raycast();
    if (hit == null) return false;
    int x = hit[3], y = hit[4], z = hit[5];
    if (!inBounds(x, y, z) || blocks[x][y][z] != AIR) return false;
    if (playerIntersectsBlock(x, y, z)) return false;
    setBlock(x, y, z, (byte) blockType);
    return true;
  }

  public int getBlock(int x, int y, int z) {
    if (!inBounds(x, y, z)) return 0;
    return blocks[x][y][z];
  }

  public void setBlockAt(int x, int y, int z, int blockType) {
    if (blockType < 0 || blockType > SAND || !inBounds(x, y, z)) return;
    setBlock(x, y, z, (byte) blockType);
  }

  private void initialize() {
    if (initialized) throw new IllegalStateException("This game instance can only be run once.");
    errorCallback = GLFWErrorCallback.createPrint(System.err);
    errorCallback.set();
    if (!glfwInit()) throw new IllegalStateException("GLFW initialization failed. Check your LWJGL native JARs.");
    glfwStarted = true;

    glfwDefaultWindowHints();
    glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
    glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
    glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
    glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
    glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
    glfwWindowHint(GLFW_RESIZABLE, GLFW_TRUE);

    window = glfwCreateWindow(width, height, "YouMeKa Craft", 0L, 0L);
    if (window == 0L) throw new IllegalStateException("Could not create the GLFW window.");

    GLFWVidMode mode = glfwGetVideoMode(glfwGetPrimaryMonitor());
//    if (mode != null) glfwSetWindowPos(window, (mode.width() - width) / 2, (mode.height() - height) / 2);

    glfwMakeContextCurrent(window);
    glfwSwapInterval(1);
    GL.createCapabilities();
    glReady = true;
    glfwSetInputMode(window, GLFW_CURSOR, GLFW_CURSOR_DISABLED);

    createPrograms();
    createWorldBuffers();
    createCrosshair();
    rebuildWorldMesh();

    glEnable(GL_DEPTH_TEST);
    glDepthFunc(GL_LEQUAL);
    glDisable(GL_CULL_FACE);
    glClearColor(FOG_R, FOG_G, FOG_B, 1.0f);
    glfwShowWindow(window);
    initialized = true;
  }

  private void readInput() {
    java.util.Arrays.fill(keys, false);

    // Poll only valid GLFW key codes used by the game.
    for (int key : TRACKED_KEYS) {
      keys[key] = glfwGetKey(window, key) == GLFW_PRESS;
    }

    // Mouse buttons have a contiguous valid range.
    for (int button = 0; button < mouseButtons.length; button++) {
      mouseButtons[button] =
          glfwGetMouseButton(window, button) == GLFW_PRESS;
    }

    try (MemoryStack stack = MemoryStack.stackPush()) {
      java.nio.DoubleBuffer x = stack.mallocDouble(1);
      java.nio.DoubleBuffer y = stack.mallocDouble(1);

      glfwGetCursorPos(window, x, y);

      double mx = x.get(0);
      double my = y.get(0);

      if (firstMouse) {
        lastMouseX = mx;
        lastMouseY = my;
        firstMouse = false;
      }

      mouseDeltaX = mx - lastMouseX;
      mouseDeltaY = my - lastMouseY;

      lastMouseX = mx;
      lastMouseY = my;
    }
  }

  private void render() {
    try (MemoryStack stack = MemoryStack.stackPush()) {
      IntBuffer w = stack.mallocInt(1);
      IntBuffer h = stack.mallocInt(1);
      glfwGetFramebufferSize(window, w, h);
      width = Math.max(1, w.get(0));
      height = Math.max(1, h.get(0));
    }
    glViewport(0, 0, width, height);
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);

    if (meshDirty) rebuildWorldMesh();

    double eyeX = playerX;
    double eyeY = playerY + EYE_HEIGHT;
    double eyeZ = playerZ;
    double cosPitch = Math.cos(pitch);
    double dirX = Math.sin(yaw) * cosPitch;
    double dirY = Math.sin(pitch);
    double dirZ = -Math.cos(yaw) * cosPitch;

    float[] projection = perspective((float) Math.toRadians(70.0), (float) width / (float) height,
        0.08f, 110.0f);
    float[] view = lookAt((float) eyeX, (float) eyeY, (float) eyeZ,
        (float) (eyeX + dirX), (float) (eyeY + dirY), (float) (eyeZ + dirZ));

    glUseProgram(worldProgram);
    putMatrix(projectionBuffer, projection);
    putMatrix(viewBuffer, view);
    glUniformMatrix4fv(projectionLocation, false, projectionBuffer);
    glUniformMatrix4fv(viewLocation, false, viewBuffer);
    glUniform3f(fogColorLocation, FOG_R, FOG_G, FOG_B);
    glUniform1f(fogDensityLocation, 0.0125f);
    glBindVertexArray(worldVao);
    glDrawArrays(GL_TRIANGLES, 0, worldVertexCount);
    glBindVertexArray(0);

    glDisable(GL_DEPTH_TEST);
    glUseProgram(crosshairProgram);
    glBindVertexArray(crosshairVao);
    glLineWidth(2.0f);
    glDrawArrays(GL_LINES, 0, 4);
    glBindVertexArray(0);
    glEnable(GL_DEPTH_TEST);

    double now = glfwGetTime();
    if (now - lastTitleUpdate > 0.25) {
      glfwSetWindowTitle(window, String.format(
          "YouMeKa Craft | %.1f, %.1f, %.1f | %s | WASD / Space / Shift / LMB / RMB / 1-6",
          playerX, playerY, playerZ, blockName(selectedBlockType)));
      lastTitleUpdate = now;
    }
  }

  private void createPrograms() {
    String vertex = """
        #version 330 core
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aColor;
        uniform mat4 uProjection;
        uniform mat4 uView;
        out vec3 vColor;
        out float vDistance;
        void main() {
          vec4 viewPosition = uView * vec4(aPosition, 1.0);
          gl_Position = uProjection * viewPosition;
          vColor = aColor;
          vDistance = length(viewPosition.xyz);
        }
        """;
    String fragment = """
        #version 330 core
        in vec3 vColor;
        in float vDistance;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        out vec4 fragColor;
        void main() {
          float fog = clamp(exp(-pow(vDistance * uFogDensity, 2.0)), 0.0, 1.0);
          vec3 color = mix(uFogColor, vColor, fog);
          fragColor = vec4(color, 1.0);
        }
        """;
    worldProgram = linkProgram(vertex, fragment);
    projectionLocation = glGetUniformLocation(worldProgram, "uProjection");
    viewLocation = glGetUniformLocation(worldProgram, "uView");
    fogColorLocation = glGetUniformLocation(worldProgram, "uFogColor");
    fogDensityLocation = glGetUniformLocation(worldProgram, "uFogDensity");

    String crossVertex = """
        #version 330 core
        layout(location = 0) in vec2 aPosition;
        void main() { gl_Position = vec4(aPosition, 0.0, 1.0); }
        """;
    String crossFragment = """
        #version 330 core
        out vec4 fragColor;
        void main() { fragColor = vec4(1.0, 1.0, 1.0, 0.92); }
        """;
    crosshairProgram = linkProgram(crossVertex, crossFragment);
  }

  private void createWorldBuffers() {
    worldVao = glGenVertexArrays();
    worldVbo = glGenBuffers();
    glBindVertexArray(worldVao);
    glBindBuffer(GL_ARRAY_BUFFER, worldVbo);
    glBufferData(GL_ARRAY_BUFFER, 0L, GL_STATIC_DRAW);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 3, GL_FLOAT, false, 6 * Float.BYTES, 0L);
    glEnableVertexAttribArray(1);
    glVertexAttribPointer(1, 3, GL_FLOAT, false, 6 * Float.BYTES, 3L * Float.BYTES);
    glBindVertexArray(0);
  }

  private void createCrosshair() {
    crosshairVao = glGenVertexArrays();
    crosshairVbo = glGenBuffers();
    FloatBuffer data = directFloats(8);
    data.put(new float[]{-0.014f, 0.0f, 0.014f, 0.0f, 0.0f, -0.020f, 0.0f, 0.020f}).flip();
    glBindVertexArray(crosshairVao);
    glBindBuffer(GL_ARRAY_BUFFER, crosshairVbo);
    glBufferData(GL_ARRAY_BUFFER, data, GL_STATIC_DRAW);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 2, GL_FLOAT, false, 2 * Float.BYTES, 0L);
    glBindVertexArray(0);
  }

  private void rebuildWorldMesh() {
    FloatBuilder mesh = new FloatBuilder(160_000);
    for (int x = 0; x < WORLD_X; x++) {
      for (int y = 0; y < WORLD_Y; y++) {
        for (int z = 0; z < WORLD_Z; z++) {
          byte block = blocks[x][y][z];
          if (block == AIR) continue;
          for (int face = 0; face < 6; face++) {
            int[] n = NEIGHBORS[face];
            if (blockAtOrAir(x + n[0], y + n[1], z + n[2]) == AIR) {
              emitFace(mesh, x, y, z, block, face);
            }
          }
        }
      }
    }
    float[] values = mesh.toArray();
    FloatBuffer data = directFloats(values.length);
    data.put(values).flip();
    glBindBuffer(GL_ARRAY_BUFFER, worldVbo);
    glBufferData(GL_ARRAY_BUFFER, data, GL_STATIC_DRAW);
    worldVertexCount = values.length / 6;
    meshDirty = false;
  }

  private void emitFace(FloatBuilder mesh, int x, int y, int z, byte block, int face) {
    float[] color = blockColor(block);
    float light = FACE_LIGHT[face];
    for (int index : TRIANGLE_CORNERS) {
      float[] p = FACE_CORNERS[face][index];
      mesh.add(x + p[0], y + p[1], z + p[2],
          color[0] * light, color[1] * light, color[2] * light);
    }
  }

  private float[] blockColor(byte block) {
    return switch (block) {
      case GRASS -> COLOR_GRASS;
      case DIRT -> COLOR_DIRT;
      case STONE -> COLOR_STONE;
      case WOOD -> COLOR_WOOD;
      case LEAVES -> COLOR_LEAVES;
      case SAND -> COLOR_SAND;
      default -> COLOR_STONE;
    };
  }

  private int[] raycast() {
    double eyeX = playerX;
    double eyeY = playerY + EYE_HEIGHT;
    double eyeZ = playerZ;
    double cosPitch = Math.cos(pitch);
    double dirX = Math.sin(yaw) * cosPitch;
    double dirY = Math.sin(pitch);
    double dirZ = -Math.cos(yaw) * cosPitch;

    int lastX = Integer.MIN_VALUE;
    int lastY = Integer.MIN_VALUE;
    int lastZ = Integer.MIN_VALUE;
    for (int step = 1; step <= 120; step++) {
      double distance = step * 0.05;
      int bx = (int) Math.floor(eyeX + dirX * distance);
      int by = (int) Math.floor(eyeY + dirY * distance);
      int bz = (int) Math.floor(eyeZ + dirZ * distance);
      if (bx == lastX && by == lastY && bz == lastZ) continue;
      if (blockAtOrAir(bx, by, bz) != AIR) {
        if (lastX == Integer.MIN_VALUE) return null;
        return new int[]{bx, by, bz, lastX, lastY, lastZ};
      }
      lastX = bx;
      lastY = by;
      lastZ = bz;
    }
    return null;
  }

  private void moveAxis(int axis, double amount) {
    if (Math.abs(amount) < 0.0000001) return;
    int steps = Math.max(1, (int) Math.ceil(Math.abs(amount) / 0.18));
    double step = amount / steps;
    for (int i = 0; i < steps; i++) {
      double nx = playerX;
      double ny = playerY;
      double nz = playerZ;
      if (axis == 0) nx += step;
      else if (axis == 1) ny += step;
      else nz += step;
      if (collides(nx, ny, nz)) {
        if (axis == 1 && step < 0.0) onGround = true;
        break;
      }
      playerX = nx;
      playerY = ny;
      playerZ = nz;
    }
  }

  private boolean collides(double x, double y, double z) {
    int minX = (int) Math.floor(x - PLAYER_RADIUS + 0.001);
    int maxX = (int) Math.floor(x + PLAYER_RADIUS - 0.001);
    int minY = (int) Math.floor(y + 0.001);
    int maxY = (int) Math.floor(y + PLAYER_HEIGHT - 0.001);
    int minZ = (int) Math.floor(z - PLAYER_RADIUS + 0.001);
    int maxZ = (int) Math.floor(z + PLAYER_RADIUS - 0.001);
    for (int bx = minX; bx <= maxX; bx++) {
      for (int by = minY; by <= maxY; by++) {
        for (int bz = minZ; bz <= maxZ; bz++) {
          if (by < 0 || bx < 0 || bx >= WORLD_X || bz < 0 || bz >= WORLD_Z) return true;
          if (by < WORLD_Y && blocks[bx][by][bz] != AIR) return true;
        }
      }
    }
    return false;
  }

  private boolean playerIntersectsBlock(int bx, int by, int bz) {
    double minX = playerX - PLAYER_RADIUS;
    double maxX = playerX + PLAYER_RADIUS;
    double minY = playerY;
    double maxY = playerY + PLAYER_HEIGHT;
    double minZ = playerZ - PLAYER_RADIUS;
    double maxZ = playerZ + PLAYER_RADIUS;
    return maxX > bx && minX < bx + 1 && maxY > by && minY < by + 1
        && maxZ > bz && minZ < bz + 1;
  }

  private void generateWorld() {
    for (int x = 0; x < WORLD_X; x++) {
      for (int z = 0; z < WORLD_Z; z++) {
        double rolling = 5.1
            + 2.0 * Math.sin(x * 0.19)
            + 1.65 * Math.cos(z * 0.17)
            + 1.05 * Math.sin((x + z) * 0.105)
            + 0.55 * Math.cos((x - z) * 0.21);
        int top = Math.max(2, Math.min(11, (int) Math.round(rolling)));
        heightMap[x][z] = top;
        for (int y = 0; y <= top; y++) {
          if (y == 0) blocks[x][y][z] = STONE;
          else if (y == top) blocks[x][y][z] = (byte) (top <= 3 ? SAND : GRASS);
          else if (y >= top - 3) blocks[x][y][z] = DIRT;
          else blocks[x][y][z] = STONE;
        }
      }
    }

    Random random = new Random(20261229L);
    for (int x = 4; x < WORLD_X - 4; x += 4) {
      for (int z = 4; z < WORLD_Z - 4; z += 4) {
        if (Math.abs(x - WORLD_X / 2) < 6 && Math.abs(z - WORLD_Z / 2) < 6) continue;
        if (random.nextDouble() > 0.24) continue;
        int ground = heightMap[x][z];
        if (blocks[x][ground][z] != GRASS) continue;
        int trunkHeight = 3 + random.nextInt(2);
        for (int y = ground + 1; y <= ground + trunkHeight; y++) {
          if (y < WORLD_Y) blocks[x][y][z] = WOOD;
        }
        int crownY = ground + trunkHeight;
        for (int dx = -2; dx <= 2; dx++) {
          for (int dz = -2; dz <= 2; dz++) {
            for (int dy = -1; dy <= 2; dy++) {
              if (Math.abs(dx) + Math.abs(dz) + Math.max(0, dy) > 5) continue;
              int tx = x + dx, ty = crownY + dy, tz = z + dz;
              if (inBounds(tx, ty, tz) && blocks[tx][ty][tz] == AIR) blocks[tx][ty][tz] = LEAVES;
            }
          }
        }
      }
    }

    int spawnX = WORLD_X / 2;
    int spawnZ = WORLD_Z / 2;
    playerX = spawnX + 0.5;
    playerZ = spawnZ + 0.5;
    playerY = heightMap[spawnX][spawnZ] + 1.02;
  }

  private void setBlock(int x, int y, int z, byte type) {
    if (!inBounds(x, y, z)) return;
    blocks[x][y][z] = type;
    meshDirty = true;
  }

  private byte blockAtOrAir(int x, int y, int z) {
    if (y < 0) return STONE;
    if (!inBounds(x, y, z)) return AIR;
    return blocks[x][y][z];
  }

  private boolean inBounds(int x, int y, int z) {
    return x >= 0 && x < WORLD_X && y >= 0 && y < WORLD_Y && z >= 0 && z < WORLD_Z;
  }

  private String blockName(int type) {
    return switch (type) {
      case GRASS -> "Grass";
      case DIRT -> "Dirt";
      case STONE -> "Stone";
      case WOOD -> "Wood";
      case LEAVES -> "Leaves";
      case SAND -> "Sand";
      default -> "Unknown";
    };
  }

  private void destroy() {
    if (window != 0L) {
      if (glReady) {
        if (crosshairVbo != 0) glDeleteBuffers(crosshairVbo);
        if (crosshairVao != 0) glDeleteVertexArrays(crosshairVao);
        if (worldVbo != 0) glDeleteBuffers(worldVbo);
        if (worldVao != 0) glDeleteVertexArrays(worldVao);
        if (worldProgram != 0) glDeleteProgram(worldProgram);
        if (crosshairProgram != 0) glDeleteProgram(crosshairProgram);
      }
      glfwDestroyWindow(window);
      window = 0L;
    }
    glReady = false;
    if (glfwStarted) glfwTerminate();
    glfwStarted = false;
    if (errorCallback != null) {
      errorCallback.free();
      errorCallback = null;
    }
    initialized = false;
  }

  private static int linkProgram(String vertexSource, String fragmentSource) {
    int vertex = compileShader(GL_VERTEX_SHADER, vertexSource);
    int fragment = compileShader(GL_FRAGMENT_SHADER, fragmentSource);
    int program = glCreateProgram();
    glAttachShader(program, vertex);
    glAttachShader(program, fragment);
    glLinkProgram(program);
    if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
      String log = glGetProgramInfoLog(program);
      glDeleteProgram(program);
      glDeleteShader(vertex);
      glDeleteShader(fragment);
      throw new IllegalStateException("Shader link failed: " + log);
    }
    glDeleteShader(vertex);
    glDeleteShader(fragment);
    return program;
  }

  private static int compileShader(int type, String source) {
    int shader = glCreateShader(type);
    glShaderSource(shader, source);
    glCompileShader(shader);
    if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
      String log = glGetShaderInfoLog(shader);
      glDeleteShader(shader);
      throw new IllegalStateException("Shader compilation failed: " + log);
    }
    return shader;
  }

  private static FloatBuffer directFloats(int count) {
    return ByteBuffer.allocateDirect(Math.max(1, count) * Float.BYTES)
        .order(ByteOrder.nativeOrder()).asFloatBuffer();
  }

  private static void putMatrix(FloatBuffer target, float[] values) {
    target.clear();
    target.put(values);
    target.flip();
  }

  private static float[] perspective(float fov, float aspect, float near, float far) {
    float f = 1.0f / (float) Math.tan(fov / 2.0f);
    float[] m = new float[16];
    m[0] = f / aspect;
    m[5] = f;
    m[10] = (far + near) / (near - far);
    m[11] = -1.0f;
    m[14] = (2.0f * far * near) / (near - far);
    return m;
  }

  private static float[] lookAt(float ex, float ey, float ez, float cx, float cy, float cz) {
    float fx = cx - ex, fy = cy - ey, fz = cz - ez;
    float fl = length(fx, fy, fz);
    fx /= fl; fy /= fl; fz /= fl;
    float sx = fy * 0.0f - fz * 1.0f;
    float sy = fz * 0.0f - fx * 0.0f;
    float sz = fx * 1.0f - fy * 0.0f;
    float sl = length(sx, sy, sz);
    sx /= sl; sy /= sl; sz /= sl;
    float ux = sy * fz - sz * fy;
    float uy = sz * fx - sx * fz;
    float uz = sx * fy - sy * fx;

    float[] m = new float[16];
    m[0] = sx; m[4] = sy; m[8] = sz;
    m[1] = ux; m[5] = uy; m[9] = uz;
    m[2] = -fx; m[6] = -fy; m[10] = -fz;
    m[12] = -(sx * ex + sy * ey + sz * ez);
    m[13] = -(ux * ex + uy * ey + uz * ez);
    m[14] = fx * ex + fy * ey + fz * ez;
    m[15] = 1.0f;
    return m;
  }

  private static float length(float x, float y, float z) {
    return (float) Math.sqrt(x * x + y * y + z * z);
  }

  private static final class FloatBuilder {
    private float[] values;
    private int size;
    FloatBuilder(int initialCapacity) { values = new float[initialCapacity]; }
    void add(float a, float b, float c, float d, float e, float f) {
      ensure(6);
      values[size++] = a; values[size++] = b; values[size++] = c;
      values[size++] = d; values[size++] = e; values[size++] = f;
    }
    private void ensure(int amount) {
      if (size + amount > values.length) {
        int capacity = Math.max(values.length * 2, size + amount);
        float[] grown = new float[capacity];
        System.arraycopy(values, 0, grown, 0, size);
        values = grown;
      }
    }
    float[] toArray() {
      float[] result = new float[size];
      System.arraycopy(values, 0, result, 0, size);
      return result;
    }
  }
}
