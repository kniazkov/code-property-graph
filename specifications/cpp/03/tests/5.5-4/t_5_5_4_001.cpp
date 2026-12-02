#include <cassert>

struct Item {
    int value;
};

int main() {
    int Item::* member = &Item::value;
    Item object;
    object.value = 1;
    assert(object.*member == 1);
    return 0;
}
