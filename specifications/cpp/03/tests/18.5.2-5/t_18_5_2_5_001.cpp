#include <cassert>
#include <typeinfo>

int main() {
    std::bad_cast e;
    assert(e.what() != 0);
    return 0;
}
