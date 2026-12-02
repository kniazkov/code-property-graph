#include <cassert>

namespace Lib {
    class Item { };
    int tag(Item) { return 1; }
}

int main() {
    Lib::Item it;
    assert(tag(it) == 1);
    return 0;
}
