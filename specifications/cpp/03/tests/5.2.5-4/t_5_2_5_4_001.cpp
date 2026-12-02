#include <cassert>

struct Item {
    int value;
};

int main() {
    Item item;
    item.value = 1;
    assert(item.value == 1);
    return 0;
}
