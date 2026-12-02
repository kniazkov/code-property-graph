#include <cassert>

int main() {
    int* pointer = new int(2);
    assert(*pointer == 2);
    delete pointer;
    return 0;
}
