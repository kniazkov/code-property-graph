#include <cassert>
#include <cstdlib>

static int allocations = 0;

void* operator new(std::size_t n) {
    ++allocations;
    return std::malloc(n ? n : 1);
}

void operator delete(void* p) {
    std::free(p);
}

int main() {
    int* p = new int(3);
    assert(allocations == 1);
    delete p;
    return 0;
}
