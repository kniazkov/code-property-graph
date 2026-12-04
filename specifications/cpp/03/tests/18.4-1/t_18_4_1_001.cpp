#include <cassert>
#include <new>

int main() {
    std::bad_alloc* p = 0;
    assert(p == 0);
    int* q = new int(1);
    delete q;
    return 0;
}
