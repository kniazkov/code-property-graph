#include <cassert>

struct Box {
    int value;
    int read() const { return this->value; }
};

int main() {
    Box box;
    box.value = 7;
    assert(box.read() == 7);
    return 0;
}
