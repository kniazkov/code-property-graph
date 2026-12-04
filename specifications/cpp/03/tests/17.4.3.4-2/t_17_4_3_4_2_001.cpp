#include <cassert>
#include <cstdlib>
#include <new>

void* operator new(std::size_t n) {
    return std::malloc(n ? n : 1);
}

void operator delete(void* p) {
    std::free(p);
}

void* operator new[](std::size_t n) {
    return std::malloc(n ? n : 1);
}

void operator delete[](void* p) {
    std::free(p);
}

int main() {
    int* p = new int(2);
    int* q = new int[2];
    assert(*p == 2);
    delete p;
    delete[] q;
    return 0;
}
