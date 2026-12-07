#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.insert(1, 2, 'X');
    assert(s == "aXXb");
    return 0;
}
