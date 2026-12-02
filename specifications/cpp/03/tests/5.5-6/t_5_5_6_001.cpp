#include <cassert>

struct Item {
    int value;
    int read() { return value; }
};

int main() {
    int (Item::*member)() = &Item::read;
    Item object;
    object.value = 5;
    assert((object.*member)() == 5);
    return 0;
}
