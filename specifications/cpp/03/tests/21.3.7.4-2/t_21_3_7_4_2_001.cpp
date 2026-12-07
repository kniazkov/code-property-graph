#include <cassert>
#include <string>

int main() {
    assert("ab" < std::string("ac"));
    return 0;
}
