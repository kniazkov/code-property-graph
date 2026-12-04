#include <cassert>
#include <exception>

int main() {
    assert(!std::uncaught_exception());
    return 0;
}
