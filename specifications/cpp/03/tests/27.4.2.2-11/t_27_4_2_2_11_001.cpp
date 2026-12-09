#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::streamsize old = os.precision();
    std::streamsize ret = os.precision(3);
    return (ret == old) ? 0 : 1;
}
