#include <cassert>

int main() {
    assert(sizeof(1.5) == sizeof(double));
    assert(sizeof(1.5f) == sizeof(float));
    assert(sizeof(1.5l) == sizeof(long double));
    assert(1e3 == 1000.0);
    assert(.5 == 0.5);
    assert(5. == 5.0);
    return 0;
}
