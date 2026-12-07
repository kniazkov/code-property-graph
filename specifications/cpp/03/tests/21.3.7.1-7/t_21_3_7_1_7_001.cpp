#include <cassert>
#include <string>

int main() {
    assert((std::string("ab") + 'c') == "abc");
    return 0;
}
