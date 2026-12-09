#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.setf(std::ios_base::boolalpha);
    std::noboolalpha(os);
    return ((os.flags() & std::ios_base::boolalpha) == 0) ? 0 : 1;
}
