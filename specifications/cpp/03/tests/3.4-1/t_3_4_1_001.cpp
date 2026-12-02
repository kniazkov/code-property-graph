#include <cassert>

int f(int x) { return x; }
double f(double x) { return x; }

int main() {
    assert(f(1) == 1);
    return 0;
}
