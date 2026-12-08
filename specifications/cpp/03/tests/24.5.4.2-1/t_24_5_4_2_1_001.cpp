#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostreambuf_iterator<char> it(os);
    it = 'q';
    assert(os.str() == "q");
    return 0;
}
