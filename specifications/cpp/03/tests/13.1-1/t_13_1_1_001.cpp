#include <cassert>

int f(int x) { return x; }
double f(double x) { return x; }

int main() {
    assert(f(1) == 1);
    assert(f(1.5) == 1.5);
    return 0;
}
