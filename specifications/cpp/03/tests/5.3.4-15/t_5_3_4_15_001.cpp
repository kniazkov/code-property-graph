#include <cassert>

int main() {
    int* pointer = new int(4);
    assert(*pointer == 4);
    delete pointer;
    return 0;
}
