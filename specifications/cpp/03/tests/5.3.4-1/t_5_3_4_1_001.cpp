#include <cassert>

int main() {
    int* pointer = new int(5);
    assert(*pointer == 5);
    delete pointer;
    return 0;
}
