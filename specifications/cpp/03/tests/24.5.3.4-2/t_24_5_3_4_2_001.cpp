#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("ab");
    std::istreambuf_iterator<char> it(is);
    std::istreambuf_iterator<char>& ref = ++it;
    assert(*ref == 'b');
    return 0;
}
