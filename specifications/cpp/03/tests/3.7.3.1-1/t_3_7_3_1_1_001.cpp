#include <cassert>
#include <cstddef>
#include <cstdlib>

void* operator new(std::size_t size) {
    return std::malloc(size);
}

void operator delete(void* p) {
    std::free(p);
}

int main() {
    int* p = new int(4);
    assert(*p == 4);
    delete p;
    return 0;
}
