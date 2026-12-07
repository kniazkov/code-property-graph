#include <cassert>
#include <cstdlib>

int main() {
    void* p = std::malloc(8);
    assert(p != 0);
    std::free(p);
    assert(true);
    return 0;
}
