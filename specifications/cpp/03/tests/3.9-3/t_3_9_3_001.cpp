#include <cassert>
#include <cstring>

struct Pod {
    int value;
};

int main() {
    Pod source;
    source.value = 7;
    Pod target;
    std::memcpy(&target, &source, sizeof(Pod));
    assert(target.value == 7);
    return 0;
}
