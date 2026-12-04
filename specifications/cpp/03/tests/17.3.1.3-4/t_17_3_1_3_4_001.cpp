#include <cassert>
#include <cstdlib>

static bool used = false;

void* operator new(std::size_t n) {
    used = true;
    return std::malloc(n ? n : 1);
}

void operator delete(void* p) {
    std::free(p);
}

int main() {
    int* p = new int(3);
    assert(used);
    delete p;
    return 0;
}
