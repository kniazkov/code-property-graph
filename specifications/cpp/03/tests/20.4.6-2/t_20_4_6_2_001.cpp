#include <cassert>
#include <cstdlib>

int main() {
    void* p = std::calloc(2, 2);
    assert(p != 0);
    std::free(p);
    return 0;
}
