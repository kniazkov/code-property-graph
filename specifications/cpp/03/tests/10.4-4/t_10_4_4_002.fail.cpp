struct Base {
    virtual int f() = 0;
};
struct Mid : Base { };

int main() {
    Mid m;
    return 0;
}
