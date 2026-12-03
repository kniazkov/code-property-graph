#include <cassert>

int abs(int x) { return x < 0 ? -x : x; }
double abs(double x) { return x < 0 ? -x : x; }

int main() {
    assert(abs(-2) == 2);
    assert(abs(-2.5) == 2.5);
    return 0;
}
