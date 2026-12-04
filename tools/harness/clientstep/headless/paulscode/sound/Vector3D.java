package paulscode.sound;

/** Headless stub matching {@code paulscode.sound.Vector3D}. */
public class Vector3D {
  public float x;
  public float y;
  public float z;

  public Vector3D() {
  }

  public Vector3D(float nx, float ny, float nz) {
    this.x = nx;
    this.y = ny;
    this.z = nz;
  }

  @Override
  public Vector3D clone() {
    return new Vector3D(x, y, z);
  }

  public Vector3D add(Vector3D a, Vector3D b) {
    return new Vector3D(a.x + b.x, a.y + b.y, a.z + b.z);
  }

  public Vector3D subtract(Vector3D a, Vector3D b) {
    return new Vector3D(a.x - b.x, a.y - b.y, a.z - b.z);
  }

  public float length() {
    return (float) Math.sqrt(x * x + y * y + z * z);
  }

  public void normalize() {
    double t = Math.sqrt(x * x + y * y + z * z);
    if (t != 0.0D) {
      x = (float) (x / t);
      y = (float) (y / t);
      z = (float) (z / t);
    }
  }
}
