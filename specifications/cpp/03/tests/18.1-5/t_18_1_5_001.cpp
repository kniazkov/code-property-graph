#include <cassert>
#include <cstddef>

struct Pod { int a; int b; };

int main() {
    assert(offsetof(Pod, b) == sizeof(int));
    return 0;
}
