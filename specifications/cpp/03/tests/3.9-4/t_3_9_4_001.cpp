#include <cassert>

struct Pod {
    int value;
};

int main() {
    Pod p;
    p.value = 3;
    assert(sizeof(Pod) >= sizeof(int));
    return 0;
}
