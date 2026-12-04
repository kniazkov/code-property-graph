#include <cassert>
#include <cstdlib>
#include <new>

void* operator new[](std::size_t n, const std::nothrow_t&) {
    return std::malloc(n ? n : 1);
}

void operator delete[](void* p, const std::nothrow_t&) {
    std::free(p);
}

int main() {
    int* p = new (std::nothrow) int[2];
    assert(p != 0);
    delete[] p;
    return 0;
}
