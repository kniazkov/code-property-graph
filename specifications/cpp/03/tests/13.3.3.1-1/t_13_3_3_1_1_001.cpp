#include <cassert>

int f(double x) { return (int)x; }

int main() {
    assert(f(2) == 2);
    return 0;
}
