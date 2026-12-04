#include <cassert>
#include <cstdlib>

void f() { }

int main() {
    std::atexit(f);
    assert(true);
    return 0;
}
