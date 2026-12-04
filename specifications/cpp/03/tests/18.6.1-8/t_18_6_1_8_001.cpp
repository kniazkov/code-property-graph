#include <cassert>
#include <exception>

int main() {
    std::exception e;
    assert(e.what() != 0);
    return 0;
}
