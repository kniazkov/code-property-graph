#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::streamsize old = os.width();
    std::streamsize ret = os.width(5);
    return (ret == old) ? 0 : 1;
}
