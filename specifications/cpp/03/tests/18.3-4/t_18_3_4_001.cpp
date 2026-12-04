#include <cassert>
#include <cstdlib>

void f() { }

int main() {
    assert(std::atexit(f) == 0);
    return 0;
}
