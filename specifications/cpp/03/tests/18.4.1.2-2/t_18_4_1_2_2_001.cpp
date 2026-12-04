#include <cassert>
#include <cstdlib>

void* operator new[](std::size_t n) {
    return std::malloc(n ? n : 1);
}

void operator delete[](void* p) {
    std::free(p);
}

int main() {
    int* p = new int[2];
    assert(p != 0);
    delete[] p;
    return 0;
}
