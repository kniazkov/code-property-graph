#include <cassert>
#include <cstdlib>

void f() { }

int main() {
    for (int i = 0; i < 32; ++i) {
        assert(std::atexit(f) == 0);
    }
    return 0;
}
