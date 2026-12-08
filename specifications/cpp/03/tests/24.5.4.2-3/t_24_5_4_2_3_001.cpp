#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostreambuf_iterator<char> it(os);
    std::ostreambuf_iterator<char>& ref = *it;
    ref = 's';
    assert(os.str() == "s");
    return 0;
}
