#include <cassert>

int f(const int& x) { return x; }

int main() {
    assert(f(3) == 3);
    return 0;
}
