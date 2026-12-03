#include <cassert>

int main() {
    char c = 'a';
    assert(sizeof(c + c) == sizeof(int));
    return 0;
}
