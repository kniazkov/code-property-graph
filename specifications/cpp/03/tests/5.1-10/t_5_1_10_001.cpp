#include <cassert>

struct Item {
    int value;
};

int main() {
    Item item;
    item.value = 3;
    assert(item.value == 3);
    int Item::* pointer = &Item::value;
    assert(item.*pointer == 3);
    return 0;
}
