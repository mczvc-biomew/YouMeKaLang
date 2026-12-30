# FastLoop API quick reference

```ymk
var FastArray = org.yumika.math.FastArray;
var FastLoop = org.yumika.math.FastLoop;
var FastMatrix = org.yumika.math.FastMatrix;

// Create vectors
var x = FastArray.arange(0.0, 100.0, 0.5);
var y = FastArray.linspace(-1.0, 1.0, 10000);
var z = FastArray.fromList([1.0, 2.0, 3.0]);

// Bulk elementwise operations
var sinX = FastLoop.unary(x, "sin");
var sumXY = FastLoop.binary(x, y, "add");
var scaled = FastLoop.scalar(sumXY, "mul", 0.25);
var affine = FastLoop.affine(scaled, 2.0, 1.0);
var fused = FastLoop.saxpy(0.5, x, y);

// Reductions and selection
var total = FastLoop.reduce(x, "sum");
var average = x.mean();
var mask = x.greaterThan(50.0);
var upperHalf = x.select(mask);

// In-place operation, no new array allocated
x.multiplyScalarInPlace(2.0);

// 2D operations
var matrix = FastMatrix.identity(3);
var vector = FastArray.of(1.0, 2.0, 3.0);
var transformed = matrix.multiply(vector);
```

The method names intentionally distinguish scalar and vector arguments (for example `addScalar` versus `add`) to keep reflective overload resolution predictable.
