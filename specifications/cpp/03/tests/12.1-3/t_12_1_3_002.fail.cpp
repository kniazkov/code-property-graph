class C {
public:
    C();
};
typedef C Alias;
Alias::Alias() { }

int main() {
    return 0;
}
