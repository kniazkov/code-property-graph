#include <cassert>
#include <new>

int main() {
    std::bad_alloc e;
    assert(e.what() != 0);
    return 0;
}
