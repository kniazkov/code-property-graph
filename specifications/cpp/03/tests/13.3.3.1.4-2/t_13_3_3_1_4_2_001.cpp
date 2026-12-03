#include <cassert>

int f(const double& x) { return (int)x; }

int main() {
    assert(f(3) == 3);
    return 0;
}
