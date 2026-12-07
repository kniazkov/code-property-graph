#include <cassert>
#include <cstdlib>

int main() {
    void* p = std::malloc(4);
    assert(p != 0);
    std::free(p);
    return 0;
}
