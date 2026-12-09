#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::boolalpha(os);
    return ((os.flags() & std::ios_base::boolalpha) != 0) ? 0 : 1;
}
