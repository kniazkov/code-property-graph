#include <cassert>
#include <cstdlib>

int main() {
    void* p = std::malloc(8);
    assert(p != 0);
    void* q = std::realloc(p, 16);
    assert(q != 0);
    std::free(q);
    return 0;
}
