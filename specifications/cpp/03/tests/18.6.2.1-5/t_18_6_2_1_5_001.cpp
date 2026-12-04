#include <cassert>
#include <exception>

int main() {
    std::bad_exception e;
    assert(e.what() != 0);
    return 0;
}
